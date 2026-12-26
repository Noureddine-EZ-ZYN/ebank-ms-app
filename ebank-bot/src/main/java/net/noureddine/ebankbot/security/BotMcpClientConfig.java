package net.noureddine.ebankbot.security;

import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import net.noureddine.ebankbot.observability.TraceContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

@Configuration
public class BotMcpClientConfig {

    /**
     * Ajoute le jeton du compte technique BOT et le contexte de trace
     * (X-Trace-Id + traceparent W3C) a chaque requete HTTP emise par
     * les clients MCP (customer, ebank, credit).
     */
    @Bean
    public McpSyncHttpClientRequestCustomizer botAuthorizationCustomizer(BotTokenProvider tokenProvider) {
        return (requestBuilder, method, uri, body, context) -> {
            requestBuilder.setHeader(HttpHeaders.AUTHORIZATION,
                    "Bearer " + tokenProvider.getAccessToken());
            String traceId = TraceContext.currentOrGenerate();
            requestBuilder.setHeader(TraceContext.TRACE_ID_HEADER, traceId);
            requestBuilder.setHeader(TraceContext.TRACEPARENT_HEADER, TraceContext.newTraceparent(traceId));
        };
    }
}
