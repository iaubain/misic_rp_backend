package rw.misic.parkingmanager.payment.models.common.form;

/**
 * Where a form field's resolved value comes from:
 * <ul>
 *   <li>{@code FORM} — user-submitted; validated against {@code typeConfiguration.validation}.</li>
 *   <li>{@code TOKEN} — pulled from the caller's session claims by {@code path}
 *       (e.g. {@code sessionId}, {@code userId}, {@code phoneNumber}).</li>
 *   <li>{@code STATIC} — literal {@code value}; used for provider ids, credentials, etc.</li>
 *   <li>{@code AUTO} — generated per call; {@code generator} picks the shape
 *       ({@code UUID}, {@code NOW_ISO}, {@code NOW_EPOCH_SECONDS}).</li>
 * </ul>
 */
public enum ValueSource {
    FORM,
    TOKEN,
    STATIC,
    AUTO
}
