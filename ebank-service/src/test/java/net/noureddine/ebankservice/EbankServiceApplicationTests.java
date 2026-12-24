package net.noureddine.ebankservice;

import net.noureddine.ebankservice.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestJwtConfig.class)
class EbankServiceApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void contextLoads() {
    }

    @Test
    void unauthenticatedRequestsAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/accounts"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/mcp"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedClientCanListAccountsButCannotUseMcp() throws Exception {
        mockMvc.perform(get("/accounts").with(clientJwt()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/mcp").with(clientJwt()))
                .andExpect(status().isForbidden());
    }

    private static JwtRequestPostProcessor clientJwt() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"))
                .jwt(token -> token
                        .claim("preferred_username", "mohammed")
                        .claim("customer_id", 1L)
                        .claim("realm_access", Map.of("roles", List.of("CLIENT"))));
    }
}
