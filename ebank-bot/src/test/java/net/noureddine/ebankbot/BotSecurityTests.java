package net.noureddine.ebankbot;

import net.noureddine.ebankbot.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.ai.mcp.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false",
        "telegram.token=",
        "spring.ai.google.genai.api-key=test-key"
})
@AutoConfigureMockMvc
@Import(TestJwtConfig.class)
class BotSecurityTests {

    @TestConfiguration
    static class TestMcpConfig {
        @Bean
        ToolCallbackProvider toolCallbackProvider() {
            return () -> new ToolCallback[0];
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unauthenticatedRequestsAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/chat").param("query", "Bonjour"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/telegram/bot-info"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void botTechnicalTokenCannotUseChatEndpoints() throws Exception {
        mockMvc.perform(get("/chat").with(botJwt()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/telegram/bot-info").with(botJwt()))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedClientCanReadBotInfo() throws Exception {
        mockMvc.perform(get("/telegram/bot-info").with(clientJwt(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void mcpEndpointIsReservedToBotRole() throws Exception {
        mockMvc.perform(get("/mcp").with(clientJwt(1L)))
                .andExpect(status().isForbidden());
    }

    private static JwtRequestPostProcessor clientJwt(long customerId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))
                .jwt(token -> token
                        .claim("preferred_username", "client" + customerId)
                        .claim("customer_id", customerId)
                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))));
    }

    private static JwtRequestPostProcessor botJwt() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_BOT"))
                .jwt(token -> token
                        .claim("preferred_username", "service-account-ebank-bot")
                        .claim("realm_access", Map.of("roles", List.of("BOT"))));
    }
}
