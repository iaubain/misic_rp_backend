package rw.misic.parkingmanager.payment.models.common.form;

/**
 * Where a field's value comes from. Fields vary by source:
 * <ul>
 *   <li>{@code FORM}  — no extra fields (value is pulled from the submitted request body).</li>
 *   <li>{@code TOKEN} — {@code path} = claim key inside the session principal.</li>
 *   <li>{@code STATIC} — {@code value} = literal.</li>
 *   <li>{@code AUTO} — {@code generator} = generator enum.</li>
 * </ul>
 */
public record FieldValue(
        ValueSource    source,
        String         path,       // TOKEN
        String         value,      // STATIC
        AutoGenerator  generator   // AUTO
) {
}
