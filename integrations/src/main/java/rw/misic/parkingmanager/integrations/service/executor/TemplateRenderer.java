package rw.misic.parkingmanager.integrations.service.executor;

import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders a template (URL / headers / body / any JSON tree) against a flat context map.
 * {@code ${key}} is replaced with {@code context.get(key).toString()}; missing keys stay as-is
 * so the executor can surface a clear "unresolved placeholder" error before it hits the wire.
 *
 * <p>Deep JSON walk: object keys preserved, text values substituted, structural scalars
 * (number / boolean) passed through.
 */
public final class TemplateRenderer {

    private TemplateRenderer() {
    }

    public static String renderString(String template, Map<String, Object> context) {
        if (template == null || template.isEmpty() || context == null || context.isEmpty()) return template;
        String out = template;
        for (Map.Entry<String, Object> e : context.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            out = out.replace("${" + e.getKey() + "}", String.valueOf(e.getValue()));
        }
        return out;
    }

    public static JsonNode renderJson(JsonNode node, Map<String, Object> context) {
        if (node == null || node.isMissingNode() || node.isNull()) return node;
        if (context == null || context.isEmpty()) return node;
        return UtilSerializer.toJsonNode(renderDeep(node, context));
    }

    private static Object renderDeep(JsonNode node, Map<String, Object> ctx) {
        if (node.isObject()) {
            Map<String, Object> out = new LinkedHashMap<>();
            node.propertyNames().forEach(f -> out.put(f, renderDeep(node.get(f), ctx)));
            return out;
        }
        if (node.isArray()) {
            List<Object> out = new ArrayList<>(node.size());
            for (int i = 0; i < node.size(); i++) out.add(renderDeep(node.get(i), ctx));
            return out;
        }
        if (node.isTextual()) {
            String raw = node.asString();
            String rendered = renderString(raw, ctx);
            // If the entire value was a single ${key} and the ctx value is numeric/bool, preserve that type
            if (raw.startsWith("${") && raw.endsWith("}") && raw.indexOf('}') == raw.length() - 1) {
                String key = raw.substring(2, raw.length() - 1);
                Object v = ctx.get(key);
                if (v instanceof Number || v instanceof Boolean) return v;
            }
            return rendered;
        }
        if (node.isBoolean()) return node.asBoolean();
        if (node.isIntegralNumber()) return node.asLong();
        if (node.isFloatingPointNumber()) return node.asDouble();
        return null;
    }
}
