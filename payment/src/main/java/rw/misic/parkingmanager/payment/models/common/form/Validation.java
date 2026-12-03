package rw.misic.parkingmanager.payment.models.common.form;

/**
 * Validation rules for a form field. {@code min}/{@code max} are LENGTH bounds for all types
 * (per the agreed shape — simpler than splitting into min/max-value). {@code min==0 && max==N}
 * ≡ exact length N.
 */
public record Validation(
        String  regex,
        Integer min,
        Integer max,
        Boolean required
) {
}
