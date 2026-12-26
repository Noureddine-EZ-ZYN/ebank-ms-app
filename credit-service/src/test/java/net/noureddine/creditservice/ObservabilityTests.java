package net.noureddine.creditservice;

import net.noureddine.creditservice.observability.TraceContext;
import net.noureddine.creditservice.observability.TraceIdFilter;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObservabilityTests {

    @Test
    void traceIdFilterReusesTraceIdSentByChatbotAndPublishesItInMdc() throws Exception {
        String traceId = "0123456789abcdef0123456789abcdef";
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp");
        request.addHeader(TraceContext.TRACE_ID_HEADER, traceId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInsideRequest = new AtomicReference<>();

        new TraceIdFilter().doFilter(request, response, (req, res) ->
                mdcInsideRequest.set(MDC.get(TraceContext.MDC_TRACE_ID)));

        assertEquals(traceId, response.getHeader(TraceContext.TRACE_ID_HEADER));
        assertEquals(traceId, mdcInsideRequest.get());
        assertNull(MDC.get(TraceContext.MDC_TRACE_ID));
    }

    @Test
    void traceIdFilterReadsW3cTraceparent() throws Exception {
        String traceId = "fedcba9876543210fedcba9876543210";
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp");
        request.addHeader(TraceContext.TRACEPARENT_HEADER,
                "00-" + traceId + "-00f067aa0ba902b7-01");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new TraceIdFilter().doFilter(request, response, (req, res) -> {
        });

        assertEquals(traceId, response.getHeader(TraceContext.TRACE_ID_HEADER));
    }

    @Test
    void traceIdFilterGeneratesTraceIdWhenNoneIsProvided() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/credits");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new TraceIdFilter().doFilter(request, response, (req, res) -> {
        });

        assertTrue(response.getHeader(TraceContext.TRACE_ID_HEADER).matches("[0-9a-f]{32}"));
    }
}
