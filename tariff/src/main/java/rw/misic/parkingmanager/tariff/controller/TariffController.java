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
import rw.misic.parkingmanager.tariff.models.common.TariffDto;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.tariff.service.common.TariffService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/tariff/tariffs")
@Tag(name = "Tariff", description = "Tariff schedules per vehicle type")
public class TariffController {

    private final TariffService service;

    public TariffController(TariffService service) {
        this.service = service;
    }

    @Operation(summary = "Create a tariff")
    @PostMapping
    public ApiResponse<Tariff> create(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody TariffDto request
    ) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Create multiple tariffs in one call")
    @PostMapping("/batch")
    public ApiResponse<List<Tariff>> createBulk(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody List<TariffDto> requests
    ) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(headers), requests));
    }

    @Operation(summary = "Get a tariff by id")
    @GetMapping("/{id}")
    public ApiResponse<Tariff> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(
            summary = "Filter tariffs with dynamic criteria + paging + sorting",
            description = "Supports dot-notation joins, e.g. field=\"vehicleType.name\" operator=LIKE value=\"car\"."
    )
    @PostMapping("/filter")
    public ApiResponse<PageResponse<Tariff>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }

    @Operation(summary = "Replace a tariff")
    @PutMapping("/{id}")
    public ApiResponse<Tariff> update(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @Valid @RequestBody TariffDto request
    ) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(headers), id, request));
    }

    @Operation(summary = "Partially update a tariff")
    @PatchMapping("/{id}")
    public ApiResponse<Tariff> patch(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @RequestBody Map<String, Object> patches
    ) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(headers), id, patches));
    }

    @Operation(summary = "Soft-delete a tariff")
    @DeleteMapping("/{id}")
    public ApiResponse<Tariff> delete(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(headers), id));
    }
}
