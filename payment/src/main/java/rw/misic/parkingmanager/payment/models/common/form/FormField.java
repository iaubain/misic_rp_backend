package rw.misic.parkingmanager.payment.models.common.form;

/** One field in a payment method's form config. Serialized as part of {@code payment_methods.form_config}. */
public record FormField(
        String             fieldName,
        String             alias,
        TypeConfiguration  typeConfiguration,
        FieldValue         value,
        Boolean            isVisible
) {
}
