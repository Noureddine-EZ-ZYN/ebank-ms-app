package net.noureddine.ebankservice.config;

import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class FeignAuthForwardingConfigTest {

    private final FeignAuthForwardingConfig config = new FeignAuthForwardingConfig();

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void forwardsIncomingAuthorizationHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer user-token");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        RequestTemplate template = new RequestTemplate();
        config.bearerTokenForwardingInterceptor().apply(template);

        Collection<String> values = template.headers().get(HttpHeaders.AUTHORIZATION);
        assertEquals("Bearer user-token", values.iterator().next());
    }

    @Test
    void skipsWhenNoHttpRequestIsActive() {
        RequestTemplate template = new RequestTemplate();
        config.bearerTokenForwardingInterceptor().apply(template);

        assertNull(template.headers().get(HttpHeaders.AUTHORIZATION));
    }

    @Test
    void skipsWhenIncomingRequestHasNoAuthorizationHeader() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));

        RequestTemplate template = new RequestTemplate();
        config.bearerTokenForwardingInterceptor().apply(template);

        assertFalse(template.headers().containsKey(HttpHeaders.AUTHORIZATION));
    }
}
