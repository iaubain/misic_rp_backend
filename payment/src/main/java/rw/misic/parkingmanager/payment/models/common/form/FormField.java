package rw.misic.parkingmanager.payment.models.common.form;

/**
 * One field in a payment method's form config. Serialized as part of
 * {@code payment_methods.form_config}.
 *
 * @param order      display order for the UI — ascending, ties broken by array position.
 *                   Convention: 0 is the first user-facing field (msisdn/amount at the top),
 *                   99+ is for low-priority fields (description), 100+ for hidden ones.
 *                   Null is treated as "last" by consumers.
 * @param isEditable whether the UI should allow the user to change the value. STATIC /
 *                   server-sourced fields that are shown for context (e.g. a pre-filled
 *                   plate number) should set this to false so the UI renders them read-only.
 *                   Null is treated as "editable iff visible" by consumers.
 * @param prefix     normalisation prefix the server prepends to the submitted value IF the
 *                   value doesn't already start with it. Leading zeroes are stripped first,
 *                   so {@code "0785534672"} + prefix {@code "250"} → {@code "250785534672"}
 *                   and bare {@code "785534672"} → {@code "250785534672"}. Null or empty
 *                   = no-op. Only applied to FORM / FORM_OR_AUTO sourced values.
 * @param postfix    normalisation postfix — appended if the value doesn't already end with
 *                   it. Null or empty = no-op. Same source gating as {@code prefix}.
 */
public record FormField(
        String             fieldName,
        String             alias,
        TypeConfiguration  typeConfiguration,
        FieldValue         value,
        Boolean            isVisible,
        Integer            order,
        Boolean            isEditable,
        String             prefix,
        String             postfix
) {
}
