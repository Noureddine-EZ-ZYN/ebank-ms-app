package net.noureddine.ebankbot.security;

import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

@Configuration
public class BotMcpClientConfig {

    /**
     * Ajoute le jeton du compte technique BOT a chaque requete HTTP emise par
     * les clients MCP (customer, ebank, credit).
     */
    @Bean
    McpSyncHttpClientRequestCustomizer botAuthorizationCustomizer(BotTokenProvider tokenProvider) {
        return (requestBuilder, method, uri, body, context) ->
                requestBuilder.setHeader(HttpHeaders.AUTHORIZATION,
                        "Bearer " + tokenProvider.getAccessToken());
    }
}
