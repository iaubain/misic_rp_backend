package rw.misic.parkingmanager.payment.service.resolver;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.payment.models.common.form.AutoGenerator;
import rw.misic.parkingmanager.payment.models.common.form.FormField;
import rw.misic.parkingmanager.payment.models.common.form.ValueSource;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns a (form_config, submitted_form, caller_session) triple into a flat
 * {@code Map<String,Object>} suitable for feeding into {@code IntegrationUtil.invokeAsync/invokeSync}.
 *
 * <p>Source-by-source:
 * <ul>
 *   <li>{@code FORM}  → {@code submittedForm.get(fieldName)}</li>
 *   <li>{@code TOKEN} → extracted from {@link SessionLite} by {@code path}</li>
 *   <li>{@code STATIC} → literal {@code value}</li>
 *   <li>{@code AUTO}  → generated per call</li>
 * </ul>
 *
 * <p>Null / missing values land as {@code null} in the context so the template renderer
 * leaves {@code ${…}} placeholders literally — the executor's response will show the
 * upstream complaining about missing fields, which is easier to debug than a silent default.
 */
@Component
public class ContextResolver {

    /** Back-compat for callers that don't yet pre-generate the txn id. Prefer the 4-arg form. */
    public Map<String, Object> resolve(JsonNode formConfigNode, Map<String, Object> submittedForm, SessionLite session) {
        return resolve(formConfigNode, submittedForm, session, null);
    }

    public Map<String, Object> resolve(JsonNode formConfigNode, Map<String, Object> submittedForm,
                                       SessionLite session, String txnId) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (formConfigNode == null || !formConfigNode.isArray()) return ctx;
        List<FormField> fields = UtilSerializer.fromJsonNode(formConfigNode,
                new tools.jackson.core.type.TypeReference<>() {});
        if (fields == null) return ctx;

        for (FormField f : fields) {
            if (f == null || f.fieldName() == null || f.value() == null) continue;
            Object resolved = switch (f.value().source() == null ? ValueSource.FORM : f.value().source()) {
                case FORM   -> submittedForm == null ? null : submittedForm.get(f.fieldName());
                case TOKEN  -> resolveToken(f.value().path(), session);
                case STATIC -> f.value().value();
                case AUTO   -> generate(f.value().generator(), txnId);
                case FORM_OR_AUTO -> {
                    // Prefer the submitted form field named by {@code path}; if absent/blank,
                    // fall back to the declared generator.
                    Object formValue = submittedForm == null || f.value().path() == null
                            ? null
                            : submittedForm.get(f.value().path());
                    if (formValue != null && !String.valueOf(formValue).isBlank()) yield formValue;
                    yield generate(f.value().generator(), txnId);
                }
            };
            ctx.put(f.fieldName(), resolved);
        }
        return ctx;
    }

    private static Object resolveToken(String path, SessionLite session) {
        if (session == null || path == null || path.isBlank()) return null;
        return switch (path) {
            case "sessionId"     -> session.sessionId();
            case "userId"        -> session.userId();
            case "roleId"        -> session.roleId();
            case "roleName"      -> session.roleName();
            case "names"         -> session.names();
            case "phoneNumber"   -> session.phoneNumber();
            case "firebaseToken" -> session.firebaseToken();
            case "active"        -> session.active();
            default -> null;
        };
    }

    private static final DateTimeFormatter UPSTREAM_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static Object generate(AutoGenerator g, String txnId) {
        if (g == null) return UUID.randomUUID().toString();
        return switch (g) {
            case UUID                  -> UUID.randomUUID().toString();
            case NOW_ISO               -> Instant.now().toString();
            case NOW_EPOCH_SECONDS     -> Instant.now().getEpochSecond();
            case NOW_UPSTREAM_DATETIME -> LocalDateTime.now(ZoneId.systemDefault()).format(UPSTREAM_DATETIME);
            // TXN_ID without a pre-generated id degrades to a fresh UUID so the pipeline keeps
            // working; initiator paths that care about correlation always supply one.
            case TXN_ID                -> (txnId != null && !txnId.isBlank()) ? txnId : UUID.randomUUID().toString();
        };
    }
}
