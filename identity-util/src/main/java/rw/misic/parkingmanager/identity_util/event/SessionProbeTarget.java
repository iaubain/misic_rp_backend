package rw.misic.parkingmanager.identity_util.event;

import java.util.Date;

/**
 * One active session's summary — carried inside {@link SessionLocationProbeBatch}.
 * {@code firebaseToken} is the destination for the FCM probe; the location module
 * nulls it out of its outbound events (never serialised to downstream peers).
 *
 * @param lastKnownLocationUpdate server-tracked timestamp of the last recorded fix
 *                                for this session (nullable — brand-new sessions
 *                                have no fix yet; those always qualify for a probe).
 */
public record SessionProbeTarget(
        String  sessionId,
        String  userId,
        String  deviceSerialNumber,
        String  firebaseToken,
        Date    lastKnownLocationUpdate
) {
}
