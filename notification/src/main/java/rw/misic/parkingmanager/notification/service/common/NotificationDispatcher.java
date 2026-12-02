package rw.misic.parkingmanager.notification.service.common;

import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;

public interface NotificationDispatcher {

    /**
     * Attempt delivery of a single (message, kind) row. Picks a sender via round-robin,
     * tries cross-provider failover across siblings of the same kind on one attempt, then
     * updates the row: DELIVERED on any success; otherwise {@code attempt_count++},
     * {@code last_error} / {@code last_attempt_at} stamped, and status possibly flipped
     * to EXHAUSTED if the retry cap is hit.
     */
    void deliver(NotificationMessageLog row);
}
