package rw.misic.parkingmanager.identity.service.common;

import rw.misic.parkingmanager.identity.models.common.UserSessionDto;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.utilities.service.CrudService;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

public interface UserSessionService extends CrudService<UserSession, String, UserSessionDto> {

    /** Mark a session inactive and stamp session_ends. */
    UserSession endSession(RequestBaseData ctx, String id);

    /**
     * Voluntary kill — publishes {@code SessionLogoutEvent} so the shared logout listener
     * (session inactive + sessionEnds + cache evict) runs identically to the /logout flow.
     * Idempotent: a non-existent sessionId is a no-op.
     */
    void killSession(RequestBaseData ctx, String sessionId);

    /**
     * Rotate the FCM registration token on an existing session (no re-auth required).
     * The field is WRITE_ONLY on serialization — responses echo the session with the
     * token hidden.
     */
    UserSession updateFirebaseToken(RequestBaseData ctx, String sessionId, String firebaseToken);
}
