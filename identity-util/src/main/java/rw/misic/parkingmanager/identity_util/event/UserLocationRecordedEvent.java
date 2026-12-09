package rw.misic.parkingmanager.identity_util.event;

import java.util.Date;

/**
 * Payload of the {@code location.user.recorded} DomainEvent — fired by the location
 * module whenever a fresh fix is persisted. The identity module listens at lowest
 * priority and updates {@code user_sessions.location_update_timestamp}.
 *
 * <p>Lowest-priority listener because:
 * <ul>
 *   <li>It only touches a metadata column — nothing else depends on it.</li>
 *   <li>A missed update at most delays the next probe by one cycle (the probe
 *       simply treats "no last-update" as stale and probes anyway).</li>
 * </ul>
 */
public record UserLocationRecordedEvent(
        String sessionId,
        String deviceSerialNumber,
        Date   recordedAt
) {
    public static final String EVENT_TYPE = "location.user.recorded";
}
