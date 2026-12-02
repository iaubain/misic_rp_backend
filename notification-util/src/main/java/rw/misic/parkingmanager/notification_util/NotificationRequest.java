package rw.misic.parkingmanager.notification_util;

import java.util.List;
import java.util.Map;

/**
 * Data payload of a {@code DomainEvent<NotificationRequest>}. Two flavors:
 *
 * <p><b>Templated</b> — {@code templateName} points at a stored template; the listener
 * renders subject + body + metadata by substituting {@code ${key}} placeholders with
 * {@code templateValues} and fans out one message log per {@code kinds} entry on the template.
 *
 * <p><b>Custom</b> — {@code templateName = "template-custom"}. The listener skips the
 * template lookup and uses {@code customKinds} + {@code customSubject} + {@code customBody}
 * verbatim.
 *
 * <p>In both flavors {@code destination} is the raw target (email / FCM token / kafka key)
 * and {@code userId} is for audit.
 */
public record NotificationRequest(
        String templateName,
        String destination,
        String userId,
        Map<String, String> templateValues,
        List<NotificationKind> customKinds,
        String customSubject,
        String customBody
) {
    public static final String CUSTOM_TEMPLATE = "template-custom";

    public boolean isCustom() {
        return CUSTOM_TEMPLATE.equalsIgnoreCase(templateName);
    }
}
