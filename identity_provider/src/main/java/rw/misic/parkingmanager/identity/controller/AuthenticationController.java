package rw.misic.parkingmanager.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.models.common.AuthenticateRequest;
import rw.misic.parkingmanager.identity.models.common.AuthenticateResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import rw.misic.parkingmanager.identity.models.common.RefreshRequest;
import rw.misic.parkingmanager.identity.models.common.RefreshResponse;
import rw.misic.parkingmanager.identity.models.common.ValidateResponse;
import rw.misic.parkingmanager.identity.service.common.AuthenticationService;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/identityProvider/authentication")
@Tag(name = "Authentication", description = "Phone + pin login, token refresh, logout")
public class AuthenticationController {

    private final AuthenticationService service;

    public AuthenticationController(AuthenticationService service) {
        this.service = service;
    }

    @Operation(
            summary = "Authenticate",
            description = "Phone + pin + device. Delegates to the misiclegacy integration, enforces the "
                    + "role allow-list, and creates a UserSession. Response carries access + refresh tokens "
                    + "and a profile block — no internal userId is leaked."
    )
    @PostMapping("/authenticate")
    public ApiResponse<AuthenticateResponse> authenticate(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody AuthenticateRequest request
    ) {
        return ApiResponse.ok(service.authenticate(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Rotate tokens (single-use refresh)")
    @PostMapping("/refresh")
    public ApiResponse<RefreshResponse> refresh(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody RefreshRequest request
    ) {
        return ApiResponse.ok(service.refresh(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Log out — publishes SessionLogoutEvent; listener ends the session async")
    @PostMapping("/logout")
    public ApiResponse<Void> logout(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody RefreshRequest request
    ) {
        service.logout(RequestBaseData.fromHeaders(headers), request);
        return ApiResponse.ok(null, "logged out");
    }

    @Operation(
            summary = "Validate an access token",
            description = "Authorization header carries '<type> <token>'. The scheme is in the ?type= query; "
                    + "the deviceId travels in the X-Device-Id header (Bearer only — Basic ignores it). "
                    + "Order of checks: strip type prefix → expiration (no signature) → sid extraction → "
                    + "session.active + session.type match → re-derive secret from (serverKey, deviceId, sid) → "
                    + "signature verify."
    )
    @GetMapping("/validateToken")
    public ApiResponse<ValidateResponse> validate(
            @RequestHeader Map<String, String> headers,
            @RequestHeader(name = "Authorization", required = false) String authorization,
            @RequestHeader(name = "X-Device-Id", required = false) String deviceId,
            @RequestParam("type") String type
    ) {
        return ApiResponse.ok(service.validate(RequestBaseData.fromHeaders(headers), authorization, type, deviceId));
    }
}
