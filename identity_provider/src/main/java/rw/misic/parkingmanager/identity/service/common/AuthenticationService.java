package rw.misic.parkingmanager.identity.service.common;

import rw.misic.parkingmanager.identity.models.common.AuthenticateRequest;
import rw.misic.parkingmanager.identity.models.common.AuthenticateResponse;
import rw.misic.parkingmanager.identity.models.common.RefreshRequest;
import rw.misic.parkingmanager.identity.models.common.RefreshResponse;
import rw.misic.parkingmanager.identity.models.common.ValidateResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

public interface AuthenticationService {

    AuthenticateResponse authenticate(RequestBaseData ctx, AuthenticateRequest request);

    RefreshResponse refresh(RequestBaseData ctx, RefreshRequest request);

    void logout(RequestBaseData ctx, RefreshRequest request);

    ValidateResponse validate(RequestBaseData ctx, String authorizationHeader, String type, String deviceId);
}
