package rw.misic.parkingmanager.integrations.service.executor;

import tools.jackson.databind.JsonNode;

import java.util.Objects;

/**
 * Maps a failed response to a structured error. Walks the template's {@code errorMapping}
 * array of {@code {path, value?, code, message, permanent?}} entries — first entry whose
 * {@code path} resolves to the given {@code value} (or any non-null, if {@code value} absent)
 * wins. Falls through to HTTP-status-based classification.
 */
public final class ErrorMapper {

    public record Mapped(String code, String message, boolean permanent) {}

    private ErrorMapper() {
    }

    public static Mapped map(int statusCode, JsonNode responseBody, JsonNode errorMapping, String fallbackError) {
        if (errorMapping != null && errorMapping.isArray()) {
            for (int i = 0; i < errorMapping.size(); i++) {
                JsonNode entry = errorMapping.get(i);
                String path = entry.has("path") ? entry.get("path").asString() : null;
                if (path == null) continue;
                JsonNode actual = JsonPathReader.read(responseBody, path);
                JsonNode expected = entry.get("value");
                boolean match = expected == null
                        ? (actual != null && !actual.isNull())
                        : Objects.equals(stringValue(actual), stringValue(expected));
                if (match) {
                    String code = entry.has("code") ? entry.get("code").asString() : "UPSTREAM_ERROR";
                    String message = entry.has("message") ? entry.get("message").asString()
                            : "upstream rejected the call";
                    boolean permanent = entry.has("permanent") && entry.get("permanent").asBoolean(false);
                    return new Mapped(code, message, permanent);
                }
            }
        }
        if (statusCode >= 400 && statusCode < 500 && statusCode != 408 && statusCode != 429) {
            return new Mapped("UPSTREAM_" + statusCode, fallback(statusCode, fallbackError), true);
        }
        if (statusCode == 0) {
            return new Mapped("UPSTREAM_IO_ERROR", fallbackError != null ? fallbackError : "transport error", false);
        }
        return new Mapped("UPSTREAM_" + statusCode, fallback(statusCode, fallbackError), false);
    }

    private static String stringValue(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        return n.isTextual() ? n.asString() : n.toString();
    }

    private static String fallback(int status, String msg) {
        return (msg != null && !msg.isBlank()) ? msg : ("HTTP " + status);
    }
}
