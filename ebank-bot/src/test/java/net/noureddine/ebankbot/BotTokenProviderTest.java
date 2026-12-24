package net.noureddine.ebankbot;

import net.noureddine.ebankbot.security.BotTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BotTokenProviderTest {

    @Test
    void requestsClientCredentialsTokenOnceAndCachesIt() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        BotTokenProvider provider = new BotTokenProvider(
                Optional.of(builder),
                "http://keycloak.test/realms/ebank/protocol/openid-connect/token",
                "ebank-bot",
                "ebank-bot-secret");

        server.expect(requestTo("http://keycloak.test/realms/ebank/protocol/openid-connect/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("grant_type=client_credentials")))
                .andExpect(content().string(containsString("client_id=ebank-bot")))
                .andExpect(content().string(containsString("client_secret=ebank-bot-secret")))
                .andRespond(withSuccess(
                        "{\"access_token\":\"bot-token-1\",\"expires_in\":300}",
                        MediaType.APPLICATION_JSON));

        assertEquals("bot-token-1", provider.getAccessToken());
        assertEquals("bot-token-1", provider.getAccessToken());
        server.verify();
    }
}
