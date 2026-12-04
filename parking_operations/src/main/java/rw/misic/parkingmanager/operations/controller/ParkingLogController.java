package rw.misic.parkingmanager.operations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.operations.models.common.ParkInRequest;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.service.common.ParkingLogService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/parkingManager/parking")
@Tag(name = "ParkingLog", description = "park-in / park-out actions + queries")
public class ParkingLogController {

    private final ParkingLogService service;

    public ParkingLogController(ParkingLogService service) {
        this.service = service;
    }

    @Operation(summary = "Park-in a vehicle",
            description = "Creates an ONGOING log; if an active log for the same plate exists, creates " +
                    "a VERIFICATION_REQUIRED log and raises a verification inspection on the existing one. " +
                    "Session is resolved from the bearer token; never sent in the body.")
    @RequiresValidToken
    @PostMapping("/park-in")
    public ApiResponse<ParkingLog> parkIn(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody ParkInRequest request,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.parkIn(RequestBaseData.fromHeaders(headers), request, sid));
    }

    @Operation(summary = "Park-out a vehicle",
            description = "PATCH on the parking log — stamps park-out time + COMPLETED. Session from token. " +
                    "ChargeCalculationListener computes units + charges async after the response.")
    @RequiresValidToken
    @PatchMapping("/{parkingLogId}/park-out")
    public ApiResponse<ParkingLog> parkOut(
            @RequestHeader Map<String, String> headers,
            @PathVariable String parkingLogId,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.parkOut(RequestBaseData.fromHeaders(headers), parkingLogId, sid));
    }

    @Operation(summary = "Get a parking log by id")
    @RequiresValidToken
    @GetMapping("/{id}")
    public ApiResponse<ParkingLog> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Filter parking logs")
    @RequiresValidToken
    @PostMapping("/filter")
    public ApiResponse<PageResponse<ParkingLog>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }
}
