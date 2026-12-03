package rw.misic.parkingmanager.integrations.service.executor;

import tools.jackson.databind.JsonNode;

/**
 * Tiny JSONPath-ish reader supporting just {@code $.a.b[0].c}. Enough for success-criteria body
 * checks, error mapping, and response mapping. No wildcards, no filters — if we grow a real need
 * we can swap in Jayway's JsonPath; today's spec doesn't justify the dep.
 */
public final class JsonPathReader {

    private JsonPathReader() {
    }

    public static JsonNode read(JsonNode root, String path) {
        if (root == null || path == null || path.isBlank()) return null;
        String p = path.startsWith("$.") ? path.substring(2) : (path.startsWith("$") ? path.substring(1) : path);
        if (p.isEmpty()) return root;
        JsonNode cur = root;
        for (String segment : p.split("\\.")) {
            if (cur == null || cur.isMissingNode() || cur.isNull()) return null;
            int lb = segment.indexOf('[');
            if (lb < 0) {
                cur = cur.get(segment);
            } else {
                String name = segment.substring(0, lb);
                cur = name.isEmpty() ? cur : cur.get(name);
                int start = lb;
                while (start >= 0 && cur != null) {
                    int rb = segment.indexOf(']', start);
                    if (rb < 0) return null;
                    try {
                        int idx = Integer.parseInt(segment.substring(start + 1, rb));
                        cur = cur.isArray() && idx >= 0 && idx < cur.size() ? cur.get(idx) : null;
                    } catch (NumberFormatException ex) {
                        return null;
                    }
                    start = segment.indexOf('[', rb);
                }
            }
        }
        return cur;
    }

    public static String readString(JsonNode root, String path) {
        JsonNode n = read(root, path);
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        return n.isTextual() ? n.asString() : n.toString();
    }
}
