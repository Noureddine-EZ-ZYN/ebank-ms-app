package net.noureddine.creditservice.observability;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolution de l'identifiant de trace recu depuis le chatbot (X-Trace-Id ou
 * traceparent W3C), avec generation d'un identifiant si absent.
 */
public final class TraceContext {

    public static final String MDC_TRACE_ID = "traceId";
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
            return traceIdHeader.trim().toLowerCase(Locale.ROOT);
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

    private static boolean isValidTraceId(String value) {
        return value != null
                && TRACE_ID_PATTERN.matcher(value.trim()).matches()
                && !ZERO_TRACE_ID.equals(value.trim());
    }
}
