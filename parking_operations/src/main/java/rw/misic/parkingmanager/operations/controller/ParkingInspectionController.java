package rw.misic.parkingmanager.operations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.operations.service.common.ParkingInspectionService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/parkingManager/inspection")
@Tag(name = "ParkingInspection", description = "respond to inspection prompts")
public class ParkingInspectionController {

    private final ParkingInspectionService service;

    public ParkingInspectionController(ParkingInspectionService service) {
        this.service = service;
    }

    @Operation(summary = "Respond to an inspection",
            description = "isInParking=true marks the vehicle as still parked (clears the inspection). " +
                    "isInParking=false signals the vehicle has left — the underlying parking log is auto-completed.")
    @RequiresValidToken
    @PatchMapping
    public ApiResponse<ParkingInspectionCall> respond(
            @RequestHeader Map<String, String> headers,
            @RequestParam("id") String id,
            @RequestParam("isInParking") boolean isInParking
    ) {
        RequestBaseData ctx = RequestBaseData.fromHeaders(headers);
        return ApiResponse.ok(isInParking
                ? service.stillInParking(ctx, id)
                : service.outOfParking(ctx, id));
    }

    @Operation(summary = "Reopen an AUTO_COMPLETED inspection",
            description = "Flips an AUTO_COMPLETED inspection back to ONGOING and re-fires the " +
                    "INSPECTION_CALL FCM to the conductor. Idempotent on ONGOING rows (just " +
                    "re-fires the FCM). USER_COMPLETED rows are rejected — raise a new inspection " +
                    "instead.")
    @RequiresValidToken
    @PatchMapping("/{id}/reopen")
    public ApiResponse<ParkingInspectionCall> reopen(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.reopen(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Get an inspection by id")
    @RequiresValidToken
    @GetMapping("/{id}")
    public ApiResponse<ParkingInspectionCall> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Filter inspections")
    @RequiresValidToken
    @PostMapping("/filter")
    public ApiResponse<PageResponse<ParkingInspectionCall>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }
}
