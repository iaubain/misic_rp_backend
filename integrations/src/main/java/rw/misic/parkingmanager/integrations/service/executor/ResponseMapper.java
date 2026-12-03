package rw.misic.parkingmanager.integrations.service.executor;

import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Applies the template's {@code responseMapping} — a dictionary of {@code outputKey → JSONPath} —
 * over a successful response body. Result map is attached to the {@code IntegrationCallResult}
 * so business modules can store the extracted bits (upstream refs, status hints, etc.) without
 * parsing the raw body themselves.
 */
public final class ResponseMapper {

    private ResponseMapper() {
    }

    public static Map<String, Object> apply(JsonNode body, JsonNode mapping) {
        if (mapping == null || !mapping.isObject() || mapping.isEmpty()) return Map.of();
        Map<String, Object> out = new LinkedHashMap<>();
        mapping.propertyNames().forEach(key -> {
            JsonNode pathNode = mapping.get(key);
            if (pathNode == null || !pathNode.isTextual()) return;
            JsonNode value = JsonPathReader.read(body, pathNode.asString());
            out.put(key, toPojo(value));
        });
        return out;
    }

    private static Object toPojo(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        if (n.isTextual()) return n.asString();
        if (n.isBoolean()) return n.asBoolean();
        if (n.isIntegralNumber()) return n.asLong();
        if (n.isFloatingPointNumber()) return n.asDouble();
        return n.toString();
    }
}
