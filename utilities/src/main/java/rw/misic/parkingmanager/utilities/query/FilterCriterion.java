package rw.misic.parkingmanager.utilities.query;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class FilterCriterion {

    /** Dot-notated path. Simple field: "name". Relation: "vehicleType.name". Nested: "vehicleType.config.currency". */
    private String field;

    private FilterOperator operator;

    /**
     * For scalar operators (EQ/NEQ/GT/LT/…): single value.
     * For IN/NOT_IN: {@link java.util.List}.
     * For BETWEEN: {@link java.util.List} of exactly 2 elements.
     * For IS_NULL/IS_NOT_NULL: ignored.
     */
    private Object value;

    /** LIKE-family default is case-insensitive. Set true to force case-sensitive matching. */
    private boolean caseSensitive = false;
}
