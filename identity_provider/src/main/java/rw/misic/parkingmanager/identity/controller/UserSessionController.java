package rw.misic.parkingmanager.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PatchMapping;
import rw.misic.parkingmanager.identity.models.common.UpdateFirebaseTokenRequest;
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
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    description = "Kill scheduled — the async listener will flip the session to inactive",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "Missing / invalid Authorization or X-Device-Id header"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
                    description = "Caller's sid does not match the path id (SESSION_KILL_NOT_OWNER)")
    })
    @RequiresValidToken
    @PostMapping("/{id}/kill")
    public ApiResponse<Void> kill(
            @RequestHeader Map<String, String> headers,
            @Parameter(description = "Session id to kill. Must equal the caller's own sid.", example = "9ea3f8c1-…")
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

    @Operation(
            summary = "Rotate the caller's FCM registration token",
            description = "Lets the mobile client push a fresh firebase token without re-authenticating. "
                    + "The target session is the one encoded in the Bearer token (sid claim) — the caller "
                    + "cannot rotate anyone else's token. The field is write-only, so the response echoes "
                    + "the session with the token hidden."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    description = "Token rotated; subsequent notifications use the new token",
                    content = @Content(schema = @Schema(implementation = UserSession.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
                    description = "Missing / invalid Authorization or X-Device-Id header"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
                    description = "Session referenced by the token no longer exists")
    })
    @RequiresValidToken
    @PatchMapping("/firebase-token")
    public ApiResponse<UserSession> updateFirebaseToken(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody UpdateFirebaseTokenRequest request,
            HttpServletRequest httpRequest
    ) {
        String callerSid = (String) httpRequest.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        if (callerSid == null || callerSid.isBlank()) {
            // Belt-and-braces: @RequiresValidToken should have populated this.
            throw ApplicationException.unauthorized("SESSION_SID_MISSING",
                    "token did not resolve to a session id");
        }
        return ApiResponse.ok(service.updateFirebaseToken(
                RequestBaseData.fromHeaders(headers), callerSid, request.firebaseToken()));
    }
}
