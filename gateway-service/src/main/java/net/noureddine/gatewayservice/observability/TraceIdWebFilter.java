package net.noureddine.gatewayservice.observability;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Genere ou reprend un identifiant de trace a l'entree du gateway, le propage
 * au service cible (ebank-bot, credit-service, ...) et l'expose dans la reponse,
 * y compris pour les endpoints actuator et les reponses d'erreur de securite.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdWebFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(TraceIdWebFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String traceId = TraceContext.resolveTraceId(
                exchange.getRequest().getHeaders().getFirst(TraceContext.TRACE_ID_HEADER),
                exchange.getRequest().getHeaders().getFirst(TraceContext.TRACEPARENT_HEADER));

        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.set(TraceContext.TRACE_ID_HEADER, traceId);
                    headers.set(TraceContext.TRACEPARENT_HEADER, TraceContext.newTraceparent(traceId));
                })
                .build();

        ServerHttpResponse response = exchange.getResponse();
        response.getHeaders().set(TraceContext.TRACE_ID_HEADER, traceId);
        response.beforeCommit(() -> {
            response.getHeaders().set(TraceContext.TRACE_ID_HEADER, traceId);
            return Mono.empty();
        });

        String path = request.getPath().value();
        if (!path.startsWith("/actuator")) {
            log.info("Gateway request traceId={} method={} path={}",
                    traceId, request.getMethod(), path);
        }

        return chain.filter(exchange.mutate().request(request).build());
    }
}
