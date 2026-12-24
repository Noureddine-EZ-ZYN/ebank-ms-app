package net.noureddine.customerservice;

import net.noureddine.customerservice.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false"
})
@AutoConfigureMockMvc
@Import(TestJwtConfig.class)
class CustomerSecurityTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unauthenticatedRequestsAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/customers"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/customers/1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/telegram-links/customer/1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/telegram-links/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":1}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/telegram-links/by-chat/12345"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/mcp"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clientCannotListCustomersButCanReadOwnProfile() throws Exception {
        mockMvc.perform(get("/customers").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/customers/1").with(clientJwt(1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));

        mockMvc.perform(get("/customers/2").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/customer")
                        .with(clientJwt(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Intrus\",\"email\":\"intrus@ebank.local\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void advisorCanListAndCreateCustomers() throws Exception {
        mockMvc.perform(get("/customers").with(advisorJwt()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/customers/2").with(advisorJwt()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/customer")
                        .with(advisorJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Salma\",\"email\":\"salma@ebank.local\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Salma"));
    }

    @Test
    void clientCanOnlyManageOwnTelegramLink() throws Exception {
        mockMvc.perform(get("/telegram-links/customer/1").with(clientJwt(1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(1));

        mockMvc.perform(get("/telegram-links/customer/2").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/telegram-links/customer/2").with(clientJwt(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/telegram-links/code")
                        .with(clientJwt(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":2}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/telegram-links/code")
                        .with(clientJwt(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(1));

        mockMvc.perform(post("/telegram-links/direct")
                        .with(clientJwt(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":2,\"telegramChatId\":999,\"telegramUsername\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void advisorCannotGenerateTelegramLinkCodeForClient() throws Exception {
        mockMvc.perform(post("/telegram-links/code")
                        .with(advisorJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void botCanUseTelegramVerificationEndpointsButNotCustomerEndpoints() throws Exception {
        mockMvc.perform(post("/telegram-links/verify")
                        .with(botJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"EBK-INVALID\",\"telegramChatId\":12345}"))
                .andExpect(status().is4xxClientError());

        mockMvc.perform(get("/telegram-links/by-chat/12345").with(botJwt()))
                .andExpect(status().is4xxClientError());

        mockMvc.perform(get("/customers/1").with(botJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));

        mockMvc.perform(get("/customers").with(botJwt()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/telegram-links/code")
                        .with(botJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void mcpEndpointIsReservedToBotRole() throws Exception {
        mockMvc.perform(post("/mcp")
                        .with(clientJwt(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/mcp")
                        .with(botJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(result -> assertNotEquals(401, result.getResponse().getStatus()))
                .andExpect(result -> assertNotEquals(403, result.getResponse().getStatus()));
    }

    private static JwtRequestPostProcessor clientJwt(long customerId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))
                .jwt(token -> token
                        .claim("preferred_username", "client" + customerId)
                        .claim("customer_id", customerId)
                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))));
    }

    private static JwtRequestPostProcessor advisorJwt() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CONSEILLER"))
                .jwt(token -> token
                        .claim("preferred_username", "conseiller")
                        .claim("realm_access", Map.of("roles", List.of("CONSEILLER"))));
    }

    private static JwtRequestPostProcessor botJwt() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_BOT"))
                .jwt(token -> token
                        .claim("preferred_username", "service-account-ebank-bot")
                        .claim("realm_access", Map.of("roles", List.of("BOT"))));
    }
}
