package rw.misic.parkingmanager.integrations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import rw.misic.parkingmanager.integrations.models.common.AuthProviderDto;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.AuthProvider;
import rw.misic.parkingmanager.integrations.service.AuthProviderService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/integrations/authProvider")
@Tag(name = "AuthProvider", description = "Upstream authentication providers (Basic / Username-Password)")
public class AuthProviderController {

    private final AuthProviderService service;

    public AuthProviderController(AuthProviderService service) { this.service = service; }

    @Operation(summary = "Create an auth provider")
    @PostMapping
    public ApiResponse<AuthProvider> create(@RequestHeader Map<String, String> h, @Valid @RequestBody AuthProviderDto req) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(h), req));
    }

    @Operation(summary = "Bulk-create auth providers")
    @PostMapping("/batch")
    public ApiResponse<List<AuthProvider>> createBulk(@RequestHeader Map<String, String> h, @Valid @RequestBody List<AuthProviderDto> req) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(h), req));
    }

    @GetMapping("/{id}")
    public ApiResponse<AuthProvider> getById(@RequestHeader Map<String, String> h, @PathVariable String id) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(h), id));
    }

    @PostMapping("/filter")
    public ApiResponse<PageResponse<AuthProvider>> filter(@RequestHeader Map<String, String> h, @RequestBody FilterRequest f) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(h), f));
    }

    @PutMapping("/{id}")
    public ApiResponse<AuthProvider> update(@RequestHeader Map<String, String> h, @PathVariable String id, @Valid @RequestBody AuthProviderDto req) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(h), id, req));
    }

    @PatchMapping("/{id}")
    public ApiResponse<AuthProvider> patch(@RequestHeader Map<String, String> h, @PathVariable String id, @RequestBody Map<String, Object> p) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(h), id, p));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<AuthProvider> delete(@RequestHeader Map<String, String> h, @PathVariable String id) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(h), id));
    }
}
