package rw.misic.parkingmanager.operations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.operations.models.common.ParkInRequest;
import rw.misic.parkingmanager.operations.models.common.ParkOutRequest;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.operations.service.common.ParkingLogService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/operations/parking-logs")
@Tag(name = "ParkingLog", description = "park-in / park-out actions + queries")
public class ParkingLogController {

    private final ParkingLogService service;

    public ParkingLogController(ParkingLogService service) {
        this.service = service;
    }

    @Operation(summary = "Park-in a vehicle",
            description = "Creates an ONGOING log; if an active log for the same plate exists, creates "
                    + "a VERIFICATION_REQUIRED log and raises a verification inspection on the existing one.")
    @RequiresValidToken
    @PostMapping("/park-in")
    public ApiResponse<ParkingLog> parkIn(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody ParkInRequest request
    ) {
        return ApiResponse.ok(service.parkIn(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Park-out a vehicle",
            description = "Stamps park-out time and status=COMPLETED; the ChargeCalculationListener computes units + charges async.")
    @RequiresValidToken
    @PostMapping("/park-out")
    public ApiResponse<ParkingLog> parkOut(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody ParkOutRequest request
    ) {
        return ApiResponse.ok(service.parkOut(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Get a parking log by id")
    @GetMapping("/{id}")
    public ApiResponse<ParkingLog> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Filter parking logs")
    @PostMapping("/filter")
    public ApiResponse<PageResponse<ParkingLog>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }
}
