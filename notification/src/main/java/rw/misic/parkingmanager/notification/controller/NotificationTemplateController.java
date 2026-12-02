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
import rw.misic.parkingmanager.notification.models.common.NotificationTemplateDto;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.notification.service.common.NotificationTemplateService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notification/template")
@Tag(name = "NotificationTemplate", description = "Message templates with ${placeholder} substitution and multi-kind fan-out")
public class NotificationTemplateController {

    private final NotificationTemplateService service;

    public NotificationTemplateController(NotificationTemplateService service) {
        this.service = service;
    }

    @Operation(summary = "Create a template", description = "body may contain ${key} placeholders; kinds is a JSON array")
    @PostMapping
    public ApiResponse<NotificationTemplate> create(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody NotificationTemplateDto request
    ) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Bulk-create templates")
    @PostMapping("/batch")
    public ApiResponse<List<NotificationTemplate>> createBulk(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody List<NotificationTemplateDto> requests
    ) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(headers), requests));
    }

    @Operation(summary = "Get template by id")
    @GetMapping("/{id}")
    public ApiResponse<NotificationTemplate> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Filter templates (empty body returns all)")
    @PostMapping("/filter")
    public ApiResponse<PageResponse<NotificationTemplate>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }

    @Operation(summary = "Replace a template")
    @PutMapping("/{id}")
    public ApiResponse<NotificationTemplate> update(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @Valid @RequestBody NotificationTemplateDto request
    ) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(headers), id, request));
    }

    @Operation(summary = "Partially update a template")
    @PatchMapping("/{id}")
    public ApiResponse<NotificationTemplate> patch(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @RequestBody Map<String, Object> patches
    ) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(headers), id, patches));
    }

    @Operation(summary = "Soft-delete a template")
    @DeleteMapping("/{id}")
    public ApiResponse<NotificationTemplate> delete(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(headers), id));
    }
}
