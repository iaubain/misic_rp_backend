package rw.misic.parkingmanager.notification.controller;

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
import rw.misic.parkingmanager.notification.models.common.NotificationProviderDto;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationProvider;
import rw.misic.parkingmanager.notification.service.common.NotificationProviderService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notification/provider")
@Tag(name = "NotificationProvider", description = "SMTP / FCM / Kafka provider configurations — round-robined by kind")
public class NotificationProviderController {

    private final NotificationProviderService service;

    public NotificationProviderController(NotificationProviderService service) {
        this.service = service;
    }

    @Operation(summary = "Create a provider (disabled by default until explicitly enabled)")
    @PostMapping
    public ApiResponse<NotificationProvider> create(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody NotificationProviderDto request
    ) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Bulk-create providers")
    @PostMapping("/batch")
    public ApiResponse<List<NotificationProvider>> createBulk(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody List<NotificationProviderDto> requests
    ) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(headers), requests));
    }

    @Operation(summary = "Get provider by id")
    @GetMapping("/{id}")
    public ApiResponse<NotificationProvider> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Filter providers (empty body returns all)")
    @PostMapping("/filter")
    public ApiResponse<PageResponse<NotificationProvider>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }

    @Operation(summary = "Replace a provider")
    @PutMapping("/{id}")
    public ApiResponse<NotificationProvider> update(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @Valid @RequestBody NotificationProviderDto request
    ) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(headers), id, request));
    }

    @Operation(summary = "Partially update a provider (e.g. flip enabled, edit configuration)")
    @PatchMapping("/{id}")
    public ApiResponse<NotificationProvider> patch(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @RequestBody Map<String, Object> patches
    ) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(headers), id, patches));
    }

    @Operation(summary = "Soft-delete a provider")
    @DeleteMapping("/{id}")
    public ApiResponse<NotificationProvider> delete(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(headers), id));
    }
}
