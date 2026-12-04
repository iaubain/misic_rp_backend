package rw.misic.parkingmanager.utilities.query;

import java.util.List;

/**
 * Metadata about {@link FilterOperator}s for UI rendering. {@code valueShape} tells the
 * client how to render the right-hand-side input(s) in its filter builder.
 *
 * <ul>
 *   <li>{@code NONE} — no input (IS_NULL, IS_NOT_NULL)</li>
 *   <li>{@code SCALAR} — single value (EQ, NEQ, GT, …, LIKE family)</li>
 *   <li>{@code LIST} — array of values (IN, NOT_IN) — multi-select / chip input</li>
 *   <li>{@code PAIR} — exactly two values (BETWEEN) — two inputs side-by-side</li>
 * </ul>
 *
 * <p>{@code fieldShape} tells the client what kind of field path is acceptable:
 * <ul>
 *   <li>{@code PLAIN} — dotted entity path (e.g. {@code status}, {@code vehicleTariffType.name})</li>
 *   <li>{@code JSON_PATH} — {@code column.dot.path.inside.json} for JSON_* operators</li>
 * </ul>
 */
public record FilterOperatorInfo(
        String name,
        String label,
        String valueShape,
        String fieldShape
) {
    public static List<FilterOperatorInfo> catalog() {
        return List.of(
                new FilterOperatorInfo("EQ",            "Equals",              "SCALAR", "PLAIN"),
                new FilterOperatorInfo("NEQ",           "Not equal",           "SCALAR", "PLAIN"),
                new FilterOperatorInfo("GT",            "Greater than",        "SCALAR", "PLAIN"),
                new FilterOperatorInfo("GTE",           "Greater than or equal","SCALAR","PLAIN"),
                new FilterOperatorInfo("LT",            "Less than",           "SCALAR", "PLAIN"),
                new FilterOperatorInfo("LTE",           "Less than or equal",  "SCALAR", "PLAIN"),
                new FilterOperatorInfo("LIKE",          "Matches pattern",     "SCALAR", "PLAIN"),
                new FilterOperatorInfo("NOT_LIKE",      "Does not match",      "SCALAR", "PLAIN"),
                new FilterOperatorInfo("STARTS_WITH",   "Starts with",         "SCALAR", "PLAIN"),
                new FilterOperatorInfo("ENDS_WITH",     "Ends with",           "SCALAR", "PLAIN"),
                new FilterOperatorInfo("CONTAINS",      "Contains",            "SCALAR", "PLAIN"),
                new FilterOperatorInfo("IN",            "In list",             "LIST",   "PLAIN"),
                new FilterOperatorInfo("NOT_IN",        "Not in list",         "LIST",   "PLAIN"),
                new FilterOperatorInfo("BETWEEN",       "Between (inclusive)", "PAIR",   "PLAIN"),
                new FilterOperatorInfo("IS_NULL",       "Is empty",            "NONE",   "PLAIN"),
                new FilterOperatorInfo("IS_NOT_NULL",   "Has a value",         "NONE",   "PLAIN"),
                new FilterOperatorInfo("JSON_EQ",       "JSON equals",         "SCALAR", "JSON_PATH"),
                new FilterOperatorInfo("JSON_NEQ",      "JSON not equal",      "SCALAR", "JSON_PATH"),
                new FilterOperatorInfo("JSON_LIKE",     "JSON matches",        "SCALAR", "JSON_PATH"),
                new FilterOperatorInfo("JSON_CONTAINS", "JSON contains",       "SCALAR", "JSON_PATH")
        );
    }
}
