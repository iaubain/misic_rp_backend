package rw.misic.parkingmanager.marketplace.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.marketplace.models.common.PublishAppSupportRequest;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppSupport;
import rw.misic.parkingmanager.marketplace.service.common.AppSupportService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

/**
 * Admin CRUD + mobile-facing lookup for {@code AppSupport}. Writes are token-gated; the
 * {@code by-app} read is public so the mobile can pull support content before (or without)
 * authenticating.
 */
@RestController
@RequestMapping("/application/support")
@Tag(name = "Marketplace", description = "App support content — rich-text blocks")
public class AppSupportController {

    private final AppSupportService service;

    public AppSupportController(AppSupportService service) {
        this.service = service;
    }

    @Operation(summary = "Add a new support content row")
    @RequiresValidToken
    @PostMapping
    public ApiResponse<AppSupport> add(@Valid @RequestBody PublishAppSupportRequest request) {
        return ApiResponse.ok(service.create(request), "created");
    }

    @Operation(summary = "Soft-delete a support row")
    @RequiresValidToken
    @DeleteMapping("/{id}")
    public ApiResponse<AppSupport> remove(@PathVariable String id) {
        return ApiResponse.ok(service.softDelete(id), "deleted");
    }

    @Operation(summary = "Get a support row by id")
    @RequiresValidToken
    @GetMapping("/{id}")
    public ApiResponse<AppSupport> getById(@PathVariable String id) {
        return ApiResponse.ok(service.getById(id));
    }

    @Operation(summary = "Public — newest enabled support row for an app",
            description = "Returns the single most recent enabled row for the given appId. " +
                    "Null data when none exists. Mobile calls this directly; no auth required.")
    @GetMapping("/by-app/{appId}")
    public ApiResponse<AppSupport> getByAppId(@PathVariable String appId) {
        return ApiResponse.ok(service.getByAppId(appId).orElse(null));
    }

    @Operation(summary = "Public — context-aware support (same inputs as checkUpdate)",
            description = "Resolves the applicable release first, returns its pinned support " +
                    "row when set, otherwise falls back to the newest enabled row for appName. " +
                    "Mobile calls this directly; no auth required.")
    @GetMapping("/resolve")
    public ApiResponse<AppSupport> resolveForContext(
            @RequestParam("appName") String appName,
            @RequestParam(value = "packageName", required = false) String packageName,
            @RequestParam(value = "countryCode", required = false) String countryCode,
            @RequestParam(value = "versionCode", required = false) Integer versionCode
    ) {
        return ApiResponse.ok(service.resolveForContext(appName, packageName, countryCode, versionCode)
                .orElse(null));
    }

    @Operation(summary = "List support rows via optional appId filter (paginated, newest first)")
    @RequiresValidToken
    @GetMapping
    public ApiResponse<PageResponse<AppSupport>> list(
            @RequestParam(value = "appId", required = false) String appId
    ) {
        FilterRequest req = new FilterRequest();
        if (appId != null && !appId.isBlank()) {
            req.getFilters().add(new rw.misic.parkingmanager.utilities.query.FilterCriterion(
                    "appId",
                    rw.misic.parkingmanager.utilities.query.FilterOperator.EQ,
                    appId, false));
        }
        return ApiResponse.ok(service.filter(req));
    }

    @Operation(summary = "Filter support rows (standard filter envelope)")
    @RequiresValidToken
    @PostMapping("/filter")
    public ApiResponse<PageResponse<AppSupport>> filter(@RequestBody FilterRequest filter) {
        return ApiResponse.ok(service.filter(filter));
    }
}
