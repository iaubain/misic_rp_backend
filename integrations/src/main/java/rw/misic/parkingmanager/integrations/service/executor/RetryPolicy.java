package rw.misic.parkingmanager.integrations.service.executor;

import tools.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.Set;

/** Parsed view of {@code IntegrationTemplate.retry}. Immutable. */
public record RetryPolicy(
        int maxAttempts,
        long initialBackoffMs,
        double backoffMultiplier,
        long maxBackoffMs,
        Set<Integer> retryableStatusCodes,
        boolean retryOnIoError
) {
    private static final Set<Integer> DEFAULT_RETRYABLE = Set.of(502, 503, 504, 408, 429);

    public static RetryPolicy defaults() {
        return new RetryPolicy(1, 500, 2.0, 5_000, DEFAULT_RETRYABLE, true);
    }

    public static RetryPolicy fromJson(JsonNode node) {
        if (node == null || !node.isObject()) return defaults();
        int maxAttempts = intOr(node, "maxAttempts", 1);
        long initial = longOr(node, "initialBackoffMs", 500);
        double mult = doubleOr(node, "backoffMultiplier", 2.0);
        long cap = longOr(node, "maxBackoffMs", 5_000);
        boolean retryOnIo = node.has("retryOnIoError") && node.get("retryOnIoError").asBoolean(true);
        Set<Integer> codes = parseStatusSet(node.get("retryableStatusCodes"));
        if (codes.isEmpty()) codes = DEFAULT_RETRYABLE;
        return new RetryPolicy(Math.max(1, maxAttempts), initial, mult, cap, codes, retryOnIo);
    }

    private static int intOr(JsonNode n, String k, int d) {
        return n.has(k) && n.get(k).isIntegralNumber() ? n.get(k).asInt() : d;
    }

    private static long longOr(JsonNode n, String k, long d) {
        return n.has(k) && n.get(k).isIntegralNumber() ? n.get(k).asLong() : d;
    }

    private static double doubleOr(JsonNode n, String k, double d) {
        return n.has(k) && n.get(k).isFloatingPointNumber() ? n.get(k).asDouble()
                : n.has(k) && n.get(k).isIntegralNumber() ? n.get(k).asInt() : d;
    }

    private static Set<Integer> parseStatusSet(JsonNode node) {
        Set<Integer> out = new HashSet<>();
        if (node == null || !node.isArray()) return out;
        for (int i = 0; i < node.size(); i++) {
            JsonNode v = node.get(i);
            if (v.isIntegralNumber()) out.add(v.asInt());
        }
        return out;
    }

    public long backoff(int attemptIndex) {
        double delay = initialBackoffMs * Math.pow(backoffMultiplier, Math.max(0, attemptIndex));
        return Math.min(maxBackoffMs, (long) delay);
    }
}
