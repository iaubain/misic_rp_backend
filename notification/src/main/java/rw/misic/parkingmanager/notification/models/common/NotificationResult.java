package rw.misic.parkingmanager.notification.models.common;

/**
 * What a {@code NotificationSender.send} returns.
 *
 * <p>{@code success=true} is the only path that stamps a {@code NotificationMessageLog} row
 * as DELIVERED; any other outcome is recorded as an attempt and kicks over to the next
 * sibling (cross-provider failover). The {@code permanent} flag classifies failures so the
 * dispatcher can decide whether to flip the row to {@code FAILED} (give up immediately) or
 * leave it {@code PENDING} for the retry scheduler.
 *
 * <p>Permanent examples: FCM {@code INVALID_ARGUMENT} / {@code UNREGISTERED} /
 * {@code SENDER_ID_MISMATCH}; SMTP 5.x.x permanent bounces; Kafka ACL / unknown topic.
 * Transient examples: network timeout, 5xx responses, FCM {@code UNAVAILABLE} / {@code INTERNAL},
 * Kafka broker momentarily offline.
 */
public record NotificationResult(
        boolean success,
        String providerName,
        String errorMessage,
        boolean permanent
) {
    public static NotificationResult ok(String providerName) {
        return new NotificationResult(true, providerName, null, false);
    }

    public static NotificationResult fail(String providerName, String errorMessage) {
        return new NotificationResult(false, providerName, errorMessage, false);
    }

    public static NotificationResult failPermanent(String providerName, String errorMessage) {
        return new NotificationResult(false, providerName, errorMessage, true);
    }
}
