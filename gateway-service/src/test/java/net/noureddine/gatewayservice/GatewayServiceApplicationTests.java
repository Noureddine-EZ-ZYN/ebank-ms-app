package net.noureddine.gatewayservice;

import net.noureddine.gatewayservice.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureWebTestClient
@Import(TestJwtConfig.class)
class GatewayServiceApplicationTests {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void contextLoads() {
    }

    @Test
    void healthEndpointIsPublic() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void gatewayGeneratesTraceIdAndExposesItToClient() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Trace-Id")
                .expectHeader().valueMatches("X-Trace-Id", "^[0-9a-f]{32}$");
    }

    @Test
    void gatewayPreservesIncomingTraceId() {
        String traceId = "0123456789abcdef0123456789abcdef";
        webTestClient.get().uri("/actuator/health")
                .header("X-Trace-Id", traceId)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Trace-Id", traceId);
    }

    @Test
    void protectedRoutesRejectMissingTokenWith401() {
        webTestClient.get().uri("/credits")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.get().uri("/CUSTOMER-SERVICE/customers")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.post().uri("/credits")
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void invalidTokenIsRejectedWith401() {
        webTestClient.get().uri("/credits")
                .headers(headers -> headers.setBearerAuth("not-a-valid-jwt"))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void authenticatedRequestPassesGatewaySecurity() {
        // Sans Eureka dans les tests, la route lb://CREDIT-SERVICE renvoie 503/5xx :
        // cela prouve que la requete a franchi la securite (pas de 401/403).
        webTestClient.mutateWith(mockJwt())
                .get().uri("/credits")
                .exchange()
                .expectStatus().is5xxServerError()
                .expectHeader().exists("X-Trace-Id");
    }

    @Test
    void chatbotRouteRejectsTechnicalBotToken() {
        webTestClient.mutateWith(mockJwt().authorities(List.of(new SimpleGrantedAuthority("ROLE_BOT"))))
                .get().uri("/EBANK-BOT/chat")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void chatbotRoutePassesGatewaySecurityForClientRole() {
        // Sans Eureka ni service cible, la route n'existe pas : 404 prouve que
        // le jeton CLIENT a franchi la securite du gateway (ni 401 ni 403).
        webTestClient.mutateWith(mockJwt().authorities(List.of(new SimpleGrantedAuthority("ROLE_CLIENT"))))
                .get().uri("/EBANK-BOT/chat")
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void corsPreflightAllowsAngularOrigin() {
        webTestClient.options().uri("http://localhost:8080/credits")
                .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                        "Authorization, Content-Type, X-Source-Channel, X-Trace-Id, traceparent")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200")
                .expectHeader().valueMatches(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, ".*POST.*")
                .expectHeader().valueMatches(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, "(?i).*X-Trace-Id.*")
                .expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS);
    }

    @Test
    void corsExposesTraceIdToAngularOrigin() {
        webTestClient.mutateWith(mockJwt()).get().uri("http://localhost:8080/credits")
                .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                .exchange()
                .expectStatus().is5xxServerError()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200")
                .expectHeader().valueMatches(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "(?i).*X-Trace-Id.*")
                .expectHeader().exists("X-Trace-Id");
    }

    @Test
    void corsPreflightRejectsUnknownOrigin() {
        webTestClient.options().uri("http://localhost:8080/credits")
                .header(HttpHeaders.ORIGIN, "http://evil.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .exchange()
                .expectStatus().isForbidden();
    }
}
