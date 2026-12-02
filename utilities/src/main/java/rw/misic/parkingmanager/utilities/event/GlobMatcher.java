package rw.misic.parkingmanager.utilities.event;

/**
 * Minimalist dotted-glob matcher used by {@link DomainEventHandler#acceptedTypes}.
 *
 * <ul>
 *   <li>{@code foo.bar.baz} — exact match only.</li>
 *   <li>{@code foo.*} — matches one additional segment: {@code foo.bar} but not {@code foo.bar.baz}.</li>
 *   <li>{@code foo.**} — matches any number of trailing segments (incl. zero): {@code foo},
 *       {@code foo.bar}, {@code foo.bar.baz}.</li>
 * </ul>
 *
 * <p>No regex, no library — intentionally boring. All comparisons are case-sensitive to match
 * the CloudEvents type convention.
 */
public final class GlobMatcher {

    private GlobMatcher() {
    }

    public static boolean matches(String pattern, String type) {
        if (pattern == null || type == null) return false;
        if (pattern.equals(type)) return true;

        String[] patternSegments = pattern.split("\\.", -1);
        String[] typeSegments = type.split("\\.", -1);

        int pi = 0, ti = 0;
        while (pi < patternSegments.length && ti < typeSegments.length) {
            String p = patternSegments[pi];
            if ("**".equals(p)) {
                // Must be the trailing segment; if it isn't, treat as literal mismatch.
                if (pi != patternSegments.length - 1) return false;
                return true;
            }
            if ("*".equals(p)) {
                // Match exactly one segment.
                pi++;
                ti++;
                continue;
            }
            if (!p.equals(typeSegments[ti])) return false;
            pi++;
            ti++;
        }
        // Allow trailing ** to match the empty tail
        if (pi == patternSegments.length - 1 && "**".equals(patternSegments[pi])) return true;
        return pi == patternSegments.length && ti == typeSegments.length;
    }
}
