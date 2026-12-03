package rw.misic.parkingmanager.integrations.service.executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Evaluates whether a response matches the template's {@code successCriteria}:
 * <pre>
 *   { "expectedStatus":[200,201,202],
 *     "bodyConditions":[{"path":"$.REQUESTSTATUS","op":"EQ","value":"200"}] }
 * </pre>
 *
 * <p>Empty criteria → any 2xx is success. Body conditions are ANDed; missing path = fail.
 * Supported ops: EQ, NEQ, IN, NOT_IN, IS_NULL, IS_NOT_NULL, CONTAINS, STARTS_WITH, ENDS_WITH, REGEX.
 */
public final class SuccessClassifier {

    private static final Logger log = LoggerFactory.getLogger(SuccessClassifier.class);

    private SuccessClassifier() {
    }

    public static boolean isSuccess(int statusCode, JsonNode responseBody, JsonNode criteria) {
        if (criteria == null || criteria.isMissingNode() || criteria.isNull()) {
            return statusCode >= 200 && statusCode < 300;
        }
        Set<Integer> expected = parseStatusSet(criteria.get("expectedStatus"));
        if (expected.isEmpty()) {
            if (statusCode < 200 || statusCode >= 300) return false;
        } else if (!expected.contains(statusCode)) {
            return false;
        }
        JsonNode conditions = criteria.get("bodyConditions");
        if (conditions == null || !conditions.isArray() || conditions.isEmpty()) return true;
        for (int i = 0; i < conditions.size(); i++) {
            if (!matches(responseBody, conditions.get(i))) return false;
        }
        return true;
    }

    private static Set<Integer> parseStatusSet(JsonNode node) {
        Set<Integer> out = new HashSet<>();
        if (node == null || !node.isArray()) return out;
        for (int i = 0; i < node.size(); i++) {
            JsonNode v = node.get(i);
            if (v.isIntegralNumber()) out.add(v.asInt());
            else if (v.isTextual()) try { out.add(Integer.parseInt(v.asString())); } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    private static boolean matches(JsonNode body, JsonNode cond) {
        String path = cond.has("path") ? cond.get("path").asString() : null;
        String op   = cond.has("op") ? cond.get("op").asString() : "EQ";
        JsonNode expected = cond.get("value");
        if (path == null) return false;
        JsonNode actual = JsonPathReader.read(body, path);
        try {
            return switch (op.toUpperCase()) {
                case "EQ"            -> Objects.equals(toStr(actual), toStr(expected));
                case "NEQ"           -> !Objects.equals(toStr(actual), toStr(expected));
                case "IN"            -> inSet(actual, expected);
                case "NOT_IN"        -> !inSet(actual, expected);
                case "IS_NULL"       -> actual == null || actual.isNull() || actual.isMissingNode();
                case "IS_NOT_NULL"   -> actual != null && !actual.isNull() && !actual.isMissingNode();
                case "CONTAINS"      -> toStr(actual) != null && toStr(actual).contains(Objects.toString(toStr(expected), ""));
                case "STARTS_WITH"   -> toStr(actual) != null && toStr(actual).startsWith(Objects.toString(toStr(expected), ""));
                case "ENDS_WITH"     -> toStr(actual) != null && toStr(actual).endsWith(Objects.toString(toStr(expected), ""));
                case "REGEX"         -> toStr(actual) != null && toStr(actual).matches(toStr(expected));
                default -> { log.warn("unknown body condition op {}", op); yield false; }
            };
        } catch (Exception ex) {
            log.warn("body condition evaluation failed path={} op={}: {}", path, op, ex.getMessage());
            return false;
        }
    }

    private static boolean inSet(JsonNode actual, JsonNode expected) {
        if (expected == null || !expected.isArray()) return false;
        String a = toStr(actual);
        for (int i = 0; i < expected.size(); i++) if (Objects.equals(a, toStr(expected.get(i)))) return true;
        return false;
    }

    private static String toStr(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        return n.isTextual() ? n.asString() : n.toString();
    }
}
