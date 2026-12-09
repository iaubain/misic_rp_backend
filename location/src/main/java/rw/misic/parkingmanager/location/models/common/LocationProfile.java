package rw.misic.parkingmanager.location.models.common;

/**
 * Cadence profile the server hands to the mobile on every {@code /location} response.
 * Mobile converges within one cadence window — no out-of-band push needed.
 *
 * <ul>
 *   <li>{@link #SHIFT_BACKGROUND} — the 90% case. ~2-3 min cadence, distance gating on.</li>
 *   <li>{@link #DISPATCH_ACTIVE} — ops has a live-map open for this conductor; 60s
 *       cadence, no gating. Set per-session on {@code user_sessions.location_profile}.</li>
 *   <li>{@link #SUSPENDED} — mobile stops posting entirely. The probe cycle can still
 *       wake it via FCM {@code LOCATION_PROBE} when needed.</li>
 * </ul>
 */
public enum LocationProfile {
    SHIFT_BACKGROUND,
    DISPATCH_ACTIVE,
    SUSPENDED
}
