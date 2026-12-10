package rw.misic.parkingmanager.identity_util.event;

import tools.jackson.databind.JsonNode;

import java.util.Date;

/**
 * Payload of the {@code location.user.recorded} DomainEvent — fired by the location
 * module whenever a fresh fix is persisted. The identity module listens at lowest
 * priority and updates {@code user_sessions.last_known_location} with the full fix
 * JSON so dashboards can read a team's live positions without an extra join to
 * {@code user_locations}.
 *
 * <p>{@code lastKnownLocation} is the raw location JSON persisted on the UserLocation
 * row — same shape as {@link rw.misic.parkingmanager.identity_util.event.SessionProbeTarget#lastKnownLocation()},
 * i.e. {@code {longitude, latitude, capturedAt, other}}. Nullable only for the
 * transitional case where the emitter hasn't been upgraded yet.
 *
 * <p>Lowest-priority listener because:
 * <ul>
 *   <li>It only touches a metadata column — nothing else depends on it.</li>
 *   <li>A missed update at most delays the next probe by one cycle (the probe
 *       simply treats "no last-update" as stale and probes anyway).</li>
 * </ul>
 */
public record UserLocationRecordedEvent(
        String   sessionId,
        String   deviceSerialNumber,
        Date     recordedAt,
        JsonNode lastKnownLocation
) {
    public static final String EVENT_TYPE = "location.user.recorded";
}
