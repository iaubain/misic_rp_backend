package rw.misic.parkingmanager.identity.models.common;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthenticateResponse(
        StatusBlock status,
        SessionBlock session,
        ProfileBlock profile,
        RoleBlock role,
        DeploymentBlock deployment,
        SupervisorBlock supervisor
) {

    public static AuthenticateResponse success(
            SessionBlock session,
            ProfileBlock profile,
            RoleBlock role,
            DeploymentBlock deployment,
            SupervisorBlock supervisor
    ) {
        return new AuthenticateResponse(StatusBlock.success(), session, profile, role, deployment, supervisor);
    }

    public static AuthenticateResponse failure(StatusBlock status) {
        return new AuthenticateResponse(status, null, null, null, null, null);
    }
}
