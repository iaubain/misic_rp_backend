package rw.misic.parkingmanager.identity.service.common;

import rw.misic.parkingmanager.identity.models.common.UserSessionDto;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.utilities.service.CrudService;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

public interface UserSessionService extends CrudService<UserSession, String, UserSessionDto> {

    /** Mark a session inactive and stamp session_ends. */
    UserSession endSession(RequestBaseData ctx, String id);
}
