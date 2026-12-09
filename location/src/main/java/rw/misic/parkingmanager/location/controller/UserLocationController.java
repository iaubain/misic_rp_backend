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
import rw.misic.parkingmanager.location.models.common.CreateUserLocationRequest;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.location.service.common.UserLocationService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

@RestController
@RequestMapping("/api/v1/location")
@Tag(name = "UserLocation",
        description = "Device GPS fixes. POST records one; /filter is role-gated — role 4 (conductor) is denied by default.")
public class UserLocationController {

    private final UserLocationService service;

    public UserLocationController(UserLocationService service) {
        this.service = service;
    }

    @Operation(summary = "Record a single location fix for the current session",
            description = "Session comes from the bearer; deviceSerialNumber from the X-Device-Id header. " +
                    "Body carries the device JSON + the location JSON (longitude, latitude, speed, other).")
    @RequiresValidToken
    @PostMapping
    public ApiResponse<UserLocation> create(
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            @Valid @RequestBody CreateUserLocationRequest request,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.create(sid, deviceId, request));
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
