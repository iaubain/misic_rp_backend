package rw.misic.parkingmanager.payment.service.resolver;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.payment.models.common.form.FieldType;
import rw.misic.parkingmanager.payment.models.common.form.FormField;
import rw.misic.parkingmanager.payment.models.common.form.TypeConfiguration;
import rw.misic.parkingmanager.payment.models.common.form.Validation;
import rw.misic.parkingmanager.payment.models.common.form.ValueSource;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Validates the FORM-sourced fields of a payment method's form config against the submitted
 * body. Hidden server-sourced fields (TOKEN/STATIC/AUTO) are not validated here — the resolver
 * guarantees their shape. Errors are collected and thrown as a single
 * {@code ApplicationException(400, "VALIDATION_FAILED", …)} with a per-field message list.
 */
@Component
public class FormConfigValidator {

    public void validate(JsonNode formConfigNode, Map<String, Object> submittedForm) {
        List<String> errors = new ArrayList<>();
        if (formConfigNode == null || !formConfigNode.isArray()) return;
        List<FormField> fields = UtilSerializer.fromJsonNode(formConfigNode,
                new tools.jackson.core.type.TypeReference<>() {});
        if (fields == null) return;

        for (FormField f : fields) {
            if (f == null || f.fieldName() == null || f.value() == null) continue;
            if (f.value().source() != ValueSource.FORM) continue;
            Object raw = submittedForm == null ? null : submittedForm.get(f.fieldName());
            TypeConfiguration tc = f.typeConfiguration();
            Validation v = tc == null ? null : tc.validation();
            boolean required = v == null || v.required() == null || v.required();
            if (raw == null || (raw instanceof String s && s.isBlank())) {
                if (required) errors.add(f.fieldName() + ": is required");
                continue;
            }
            String str = String.valueOf(raw);
            if (tc != null && tc.type() == FieldType.NUMBER) {
                try { Double.parseDouble(str); }
                catch (NumberFormatException ex) { errors.add(f.fieldName() + ": must be a number"); continue; }
            }
            if (v != null) {
                int len = str.length();
                int min = v.min() == null ? 0 : v.min();
                int max = v.max() == null ? 0 : v.max();
                if (min > 0 && len < min) errors.add(f.fieldName() + ": min length " + min + " (got " + len + ")");
                if (max > 0 && len > max) errors.add(f.fieldName() + ": max length " + max + " (got " + len + ")");
                // Want exact length? set min=max=N — the two bounds above will enforce it together.
                if (v.regex() != null && !v.regex().isBlank()) {
                    try {
                        if (!Pattern.compile(v.regex()).matcher(str).matches()) {
                            errors.add(f.fieldName() + ": does not match pattern");
                        }
                    } catch (Exception ex) {
                        errors.add(f.fieldName() + ": validation regex is invalid (" + ex.getMessage() + ")");
                    }
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new ApplicationException(400, "VALIDATION_FAILED", String.join("; ", errors));
        }
    }
}
