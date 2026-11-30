package rw.misic.parkingmanager.operations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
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

    @Operation(summary = "Confirm vehicle is still in parking (clears the inspection)")
    @RequiresValidToken
    @PostMapping("/{id}/still-in-parking")
    public ApiResponse<ParkingInspectionCall> stillInParking(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.stillInParking(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Confirm vehicle has left (triggers park-out on the underlying log)")
    @RequiresValidToken
    @PostMapping("/{id}/out-of-parking")
    public ApiResponse<ParkingInspectionCall> outOfParking(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.outOfParking(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Get an inspection by id")
    @GetMapping("/{id}")
    public ApiResponse<ParkingInspectionCall> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Filter inspections")
    @PostMapping("/filter")
    public ApiResponse<PageResponse<ParkingInspectionCall>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }
}
