package rw.misic.parkingmanager.notification.service.sender;

import rw.misic.parkingmanager.notification.models.common.NotificationMessage;
import rw.misic.parkingmanager.notification.models.common.NotificationResult;
import rw.misic.parkingmanager.notification_util.NotificationKind;

/**
 * One instance per enabled {@code NotificationProvider} row. The loader builds a new
 * instance on every refresh tick that observes a change, then swaps the registry pool
 * atomically — senders are therefore effectively immutable after construction.
 */
public interface NotificationSender {

    NotificationKind kind();

    /** Provider name — mirrored into the message log's {@code deliveredBy} on success. */
    String name();

    NotificationResult send(NotificationMessage message);
}
