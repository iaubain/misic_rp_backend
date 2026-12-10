package rw.misic.parkingmanager.identity.models.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import rw.misic.parkingmanager.marketplace_util.AppUpdateInfo;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthenticateResponse(
        StatusBlock status,
        SessionBlock session,
        ProfileBlock profile,
        RoleBlock role,
        DeploymentBlock deployment,
        SupervisorBlock supervisor,
        /** Null when the request didn't carry app-identity fields or no release matches.
         *  When present, {@code requireUpdate=true} tells the mobile to auto-download. */
        AppUpdateInfo appUpdate
) {

    public static AuthenticateResponse success(
            SessionBlock session,
            ProfileBlock profile,
            RoleBlock role,
            DeploymentBlock deployment,
            SupervisorBlock supervisor,
            AppUpdateInfo appUpdate
    ) {
        return new AuthenticateResponse(StatusBlock.success(), session, profile, role,
                deployment, supervisor, appUpdate);
    }

    public static AuthenticateResponse failure(StatusBlock status) {
        return new AuthenticateResponse(status, null, null, null, null, null, null);
    }
}
