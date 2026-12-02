package rw.misic.parkingmanager.notification.models.common;

import tools.jackson.databind.JsonNode;

/**
 * Internal envelope senders consume. Rendered — no more placeholders by this point.
 * Each sender picks what it needs: EMAIL uses subject + body, FIREBASE uses subject
 * (title) + body + payload (data map), KAFKA uses body + payload.
 */
public record NotificationMessage(
        String destination,
        String subject,
        String body,
        JsonNode payload,
        String userId,
        String templateName
) {
}
