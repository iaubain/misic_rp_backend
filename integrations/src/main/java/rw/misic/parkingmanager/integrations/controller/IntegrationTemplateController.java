package rw.misic.parkingmanager.integrations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import rw.misic.parkingmanager.integrations.models.common.IntegrationTemplateDto;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.integrations.service.IntegrationTemplateService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/integrations/template")
@Tag(name = "IntegrationTemplate", description = "Upstream HTTP contracts — URL/headers/body/auth/retry/success/response-mapping")
public class IntegrationTemplateController {

    private final IntegrationTemplateService service;

    public IntegrationTemplateController(IntegrationTemplateService service) { this.service = service; }

    @Operation(summary = "Create an integration template")
    @PostMapping
    public ApiResponse<IntegrationTemplate> create(@RequestHeader Map<String, String> h, @Valid @RequestBody IntegrationTemplateDto req) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(h), req));
    }

    @PostMapping("/batch")
    public ApiResponse<List<IntegrationTemplate>> createBulk(@RequestHeader Map<String, String> h, @Valid @RequestBody List<IntegrationTemplateDto> req) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(h), req));
    }

    @GetMapping("/{id}")
    public ApiResponse<IntegrationTemplate> getById(@RequestHeader Map<String, String> h, @PathVariable String id) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(h), id));
    }

    @PostMapping("/filter")
    public ApiResponse<PageResponse<IntegrationTemplate>> filter(@RequestHeader Map<String, String> h, @RequestBody FilterRequest f) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(h), f));
    }

    @PutMapping("/{id}")
    public ApiResponse<IntegrationTemplate> update(@RequestHeader Map<String, String> h, @PathVariable String id, @Valid @RequestBody IntegrationTemplateDto req) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(h), id, req));
    }

    @PatchMapping("/{id}")
    public ApiResponse<IntegrationTemplate> patch(@RequestHeader Map<String, String> h, @PathVariable String id, @RequestBody Map<String, Object> p) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(h), id, p));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<IntegrationTemplate> delete(@RequestHeader Map<String, String> h, @PathVariable String id) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(h), id));
    }
}
