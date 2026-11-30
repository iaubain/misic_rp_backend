package rw.misic.parkingmanager.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.identity.service.common.UserSessionService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Map;

/**
 * Sessions are never created or edited through HTTP — authenticate / refresh own that.
 * Externally we expose only read (by id + filter) and a voluntary kill.
 */
@RestController
@RequestMapping("/api/v1/identityProvider/sessions")
@Tag(name = "UserSession", description = "Read + voluntary kill. Creation / mutation flow through authenticate/refresh.")
public class UserSessionController {

    private final UserSessionService service;

    public UserSessionController(UserSessionService service) {
        this.service = service;
    }

    @Operation(summary = "Get session by id")
    @GetMapping("/{id}")
    public ApiResponse<UserSession> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(
            summary = "Filter sessions",
            description = "Supports dot-notation across simple fields (userId, active, sessionStarts, …)."
    )
    @PostMapping("/filter")
    public ApiResponse<PageResponse<UserSession>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }

    @Operation(
            summary = "Kill session (voluntary logout)",
            description = "Publishes SessionLogoutEvent so the standard logout listener runs: session inactive, "
                    + "sessionEnds stamped, cache evicted. A user may only kill their own session; cross-user "
                    + "kills return 403. Idempotent on unknown ids."
    )
    @RequiresValidToken
    @PostMapping("/{id}/kill")
    public ApiResponse<Void> kill(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            HttpServletRequest request
    ) {
        String callerSid = (String) request.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        if (callerSid == null || !callerSid.equals(id)) {
            throw new ApplicationException(403, "SESSION_KILL_NOT_OWNER",
                    "a session can only be killed by its own holder");
        }
        service.killSession(RequestBaseData.fromHeaders(headers), id);
        return ApiResponse.ok(null, "session kill scheduled");
    }
}
