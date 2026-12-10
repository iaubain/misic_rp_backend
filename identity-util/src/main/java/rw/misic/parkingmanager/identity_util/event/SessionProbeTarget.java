package rw.misic.parkingmanager.identity_util.event;

import tools.jackson.databind.JsonNode;

/**
 * One active session's summary — carried inside {@link SessionLocationProbeBatch}.
 * {@code firebaseToken} is the destination for the FCM probe; the location module
 * nulls it out of its outbound events (never serialised to downstream peers).
 *
 * @param lastKnownLocation raw LocationFix JSON for the session's most recent fix
 *                          ({@code {longitude, latitude, capturedAt, other}}), as
 *                          persisted on {@code user_sessions.last_known_location}.
 *                          Null when the session has no recorded fix yet — those
 *                          always qualify for a probe. Dashboards can read it
 *                          directly to render live team positions without a join.
 */
public record SessionProbeTarget(
        String   sessionId,
        String   userId,
        String   deviceSerialNumber,
        String   firebaseToken,
        JsonNode lastKnownLocation
) {
}
