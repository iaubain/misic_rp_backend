package rw.misic.parkingmanager.tariff.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.tariff.models.common.VehicleTypeDto;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.tariff.service.common.VehicleTypeService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/tariff/vehicle-types")
@Tag(name = "VehicleType", description = "Vehicle type catalog")
public class VehicleTypeController {

    private final VehicleTypeService service;

    public VehicleTypeController(VehicleTypeService service) {
        this.service = service;
    }

    @Operation(summary = "Create a vehicle type")
    @PostMapping
    public ApiResponse<VehicleType> create(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody VehicleTypeDto request
    ) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Create multiple vehicle types in one call")
    @PostMapping("/batch")
    public ApiResponse<List<VehicleType>> createBulk(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody List<VehicleTypeDto> requests
    ) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(headers), requests));
    }

    @Operation(summary = "Get a vehicle type by id")
    @GetMapping("/{id}")
    public ApiResponse<VehicleType> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Filter vehicle types with dynamic criteria + paging + sorting")
    @PostMapping("/filter")
    public ApiResponse<PageResponse<VehicleType>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }

    @Operation(summary = "Replace a vehicle type")
    @PutMapping("/{id}")
    public ApiResponse<VehicleType> update(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @Valid @RequestBody VehicleTypeDto request
    ) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(headers), id, request));
    }

    @Operation(summary = "Partially update a vehicle type")
    @PatchMapping("/{id}")
    public ApiResponse<VehicleType> patch(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @RequestBody Map<String, Object> patches
    ) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(headers), id, patches));
    }

    @Operation(summary = "Soft-delete a vehicle type")
    @DeleteMapping("/{id}")
    public ApiResponse<VehicleType> delete(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(headers), id));
    }
}
