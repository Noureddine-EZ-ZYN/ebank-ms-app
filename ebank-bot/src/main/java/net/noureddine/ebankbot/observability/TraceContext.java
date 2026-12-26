package net.noureddine.ebankbot.observability;

import org.slf4j.MDC;

import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Contexte de trace du chatbot : identifiant de trace dans le MDC (logs) et
 * en-tetes W3C traceparent / X-Trace-Id propages aux appels MCP.
 */
public final class TraceContext {

    public static final String MDC_TRACE_ID = "traceId";
    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACEPARENT_HEADER = "traceparent";

    private static final Pattern TRACE_ID_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");
    private static final Pattern TRACEPARENT_PATTERN = Pattern.compile(
            "^00-([0-9a-fA-F]{32})-([0-9a-fA-F]{16})-[0-9a-fA-F]{2}$");
    private static final String ZERO_TRACE_ID = "00000000000000000000000000000000";

    private static final ThreadLocal<String> CURRENT_TRACE_ID = new ThreadLocal<>();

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

    public static String newTraceparent(String traceId) {
        return "00-" + traceId.toLowerCase(Locale.ROOT) + "-" + generateSpanId() + "-01";
    }

    public static String currentTraceId() {
        String traceId = CURRENT_TRACE_ID.get();
        if (traceId != null) {
            return traceId;
        }
        traceId = MDC.get(MDC_TRACE_ID);
        return isValidTraceId(traceId) ? traceId : null;
    }

    public static String currentOrGenerate() {
        String traceId = currentTraceId();
        return traceId != null ? traceId : generateTraceId();
    }

    public static void set(String traceId) {
        String normalized = isValidTraceId(traceId) ? traceId : generateTraceId();
        CURRENT_TRACE_ID.set(normalized);
        MDC.put(MDC_TRACE_ID, normalized);
    }

    public static void clear() {
        CURRENT_TRACE_ID.remove();
        MDC.remove(MDC_TRACE_ID);
    }

    public static <T> T runWithTrace(String traceId, Supplier<T> action) {
        String previous = currentTraceId();
        set(traceId);
        try {
            return action.get();
        } finally {
            if (previous != null) {
                set(previous);
            } else {
                clear();
            }
        }
    }

    public static void runWithTrace(String traceId, Runnable action) {
        runWithTrace(traceId, () -> {
            action.run();
            return null;
        });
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
