package rw.misic.parkingmanager.location.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.location.models.common.BatchUserLocationRequest;
import rw.misic.parkingmanager.location.models.common.CreateUserLocationRequest;
import rw.misic.parkingmanager.location.models.common.LocationCreateResponse;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.location.service.common.UserLocationService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

@RestController
@RequestMapping("/api/v1/location")
@Tag(name = "UserLocation",
        description = "Device GPS fixes — single + batch. /filter is role-gated — role 4 (conductor) is denied by default.")
public class UserLocationController {

    private final UserLocationService service;

    public UserLocationController(UserLocationService service) {
        this.service = service;
    }

    @Operation(summary = "Record a single location fix for the current session",
            description = "Session from the bearer; deviceSerialNumber from X-Device-Id. " +
                    "Response carries the persisted row + the cadence block the mobile should honor next.")
    @RequiresValidToken
    @PostMapping
    public ApiResponse<LocationCreateResponse> create(
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            @Valid @RequestBody CreateUserLocationRequest request,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.create(sid, deviceId, request));
    }

    @Operation(summary = "Record a batch of fixes (offline-buffer flush path)",
            description = "Up to location.batch.max-fixes (default 50) per call. Lets the mobile " +
                    "buffer fixes while offline / in battery-saver and flush them in one radio wake. " +
                    "Each fix may carry its own capturedAt; the server stamps createdDate at persist time.")
    @RequiresValidToken
    @PostMapping("/batch")
    public ApiResponse<LocationCreateResponse> createBatch(
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            @Valid @RequestBody BatchUserLocationRequest request,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.createBatch(sid, deviceId, request));
    }

    @Operation(summary = "Filter user_locations — role-gated",
            description = "Caller's role id (from the session) is checked against " +
                    "location.filter.forbidden-role-ids (default [4]). Conductors cannot query, " +
                    "operations / supervisors / admins pass through.")
    @RequiresValidToken
    @PostMapping("/filter")
    public ApiResponse<PageResponse<UserLocation>> filter(
            @RequestBody(required = false) FilterRequest filter,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.filter(sid, filter));
    }
}
