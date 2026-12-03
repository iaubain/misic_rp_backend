package rw.misic.parkingmanager.payment.service.common;

import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import tools.jackson.databind.JsonNode;

import java.util.Set;

/**
 * Classifies a generic callback payload ({@code {statusCode, message}}) using the payment
 * method's {@code callback_mapping}. Shape:
 * <pre>
 *   { "successStatusCodes": [200, 201],
 *     "errorMappings": [
 *        {"statusCode": 400, "code": "REJECTED",  "permanent": true,  "message": "optional"},
 *        {"statusCode": 500, "code": "UPSTREAM_ERROR", "permanent": false}
 *     ] }
 * </pre>
 *
 * <p>Null mapping → default: 2xx = success; 4xx = permanent failure; others = transient.
 */
public final class CallbackClassifier {

    public record Decision(boolean success, boolean permanent, String code, String message) {}

    private CallbackClassifier() {
    }

    public static Decision classify(PaymentMethod method, int statusCode, String message) {
        JsonNode mapping = method == null ? null : method.getCallbackMapping();
        if (mapping == null || mapping.isNull() || mapping.isMissingNode()) {
            return defaultClassify(statusCode, message);
        }
        Set<Integer> successSet = toIntSet(mapping.get("successStatusCodes"));
        if (successSet.contains(statusCode)) {
            return new Decision(true, false, null, null);
        }
        JsonNode errorMappings = mapping.get("errorMappings");
        if (errorMappings != null && errorMappings.isArray()) {
            for (int i = 0; i < errorMappings.size(); i++) {
                JsonNode entry = errorMappings.get(i);
                if (!entry.isObject()) continue;
                JsonNode sc = entry.get("statusCode");
                if (sc == null || !sc.isIntegralNumber() || sc.asInt() != statusCode) continue;
                String code = entry.has("code") ? entry.get("code").asString() : ("UPSTREAM_" + statusCode);
                String msg = entry.has("message") ? entry.get("message").asString() : message;
                boolean permanent = entry.has("permanent") && entry.get("permanent").asBoolean(false);
                return new Decision(false, permanent, code, msg);
            }
        }
        return defaultClassify(statusCode, message);
    }

    private static Decision defaultClassify(int statusCode, String message) {
        if (statusCode >= 200 && statusCode < 300) return new Decision(true, false, null, null);
        boolean permanent = statusCode >= 400 && statusCode < 500 && statusCode != 408 && statusCode != 429;
        return new Decision(false, permanent, "UPSTREAM_" + statusCode, message);
    }

    private static Set<Integer> toIntSet(JsonNode node) {
        if (node == null || !node.isArray()) return Set.of();
        java.util.HashSet<Integer> out = new java.util.HashSet<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode v = node.get(i);
            if (v.isIntegralNumber()) out.add(v.asInt());
            else if (v.isTextual()) try { out.add(Integer.parseInt(v.asString())); } catch (NumberFormatException ignored) {}
        }
        return out;
    }
}
