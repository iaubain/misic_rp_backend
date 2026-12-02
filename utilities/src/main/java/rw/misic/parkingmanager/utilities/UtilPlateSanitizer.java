package rw.misic.parkingmanager.utilities;

import java.util.Locale;

/**
 * Canonicalize a number plate for storage, lookup, and pattern-matching.
 *
 * <p>Rule: keep ASCII letters + digits only, uppercase, drop everything else
 * (whitespace, dashes, dots, slashes, unicode decorations, newlines from OCR, etc.).
 * All plates land in the DB in the same shape so {@code findBy...plate(...)} queries
 * and country-regex matches on the client see the exact same canonical form.
 *
 * <p>This is NOT the place to do OCR-style character substitution (e.g. {@code O → 0}).
 * The mobile OCR pipeline applies that upstream; the backend trusts what it gets.
 *
 * <pre>
 *   "RAK 433 N"   → "RAK433N"
 *   " rak-433n "  → "RAK433N"
 *   "RAK.433.N"   → "RAK433N"
 *   ""            → null
 *   null          → null
 * </pre>
 */
public final class UtilPlateSanitizer {

    private UtilPlateSanitizer() {
    }

    /**
     * @param plate raw plate from client / OCR / operator input.
     * @return canonical plate (uppercase, alphanumeric-only) or {@code null}
     *         if the input was null / blank / consisted only of punctuation.
     */
    public static String sanitize(String plate) {
        if (plate == null) return null;
        String cleaned = plate.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return cleaned.isEmpty() ? null : cleaned;
    }
}
