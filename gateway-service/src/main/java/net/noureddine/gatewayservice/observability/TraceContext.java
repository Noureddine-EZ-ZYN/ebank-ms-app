package net.noureddine.gatewayservice.observability;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Contexte de trace leger compatible W3C Trace Context (en-tete traceparent)
 * et en-tete proprietaire X-Trace-Id pour la correlation dans les logs.
 */
public final class TraceContext {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACEPARENT_HEADER = "traceparent";

    private static final Pattern TRACE_ID_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");
    private static final Pattern TRACEPARENT_PATTERN = Pattern.compile(
            "^00-([0-9a-fA-F]{32})-([0-9a-fA-F]{16})-[0-9a-fA-F]{2}$");
    private static final String ZERO_TRACE_ID = "00000000000000000000000000000000";

    private TraceContext() {
    }

    public static String resolveTraceId(String traceIdHeader, String traceparentHeader) {
        if (isValidTraceId(traceIdHeader)) {
            return traceIdHeader.toLowerCase(Locale.ROOT);
        }
        if (traceparentHeader != null) {
            Matcher matcher = TRACEPARENT_PATTERN.matcher(traceparentHeader.trim());
            if (matcher.matches() && isValidTraceId(matcher.group(1))) {
                return matcher.group(1).toLowerCase(Locale.ROOT);
            }
        }
        return generateTraceId();
    }

    public static String generateTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static String newTraceparent(String traceId) {
        return "00-" + traceId.toLowerCase(Locale.ROOT) + "-" + generateSpanId() + "-01";
    }

    private static String generateSpanId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    private static boolean isValidTraceId(String value) {
        return value != null
                && TRACE_ID_PATTERN.matcher(value.trim()).matches()
                && !ZERO_TRACE_ID.equals(value.trim());
    }
}
