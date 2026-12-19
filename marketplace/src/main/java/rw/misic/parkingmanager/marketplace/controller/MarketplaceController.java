package rw.misic.parkingmanager.marketplace.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.marketplace.models.common.CheckUpdateResponse;
import rw.misic.parkingmanager.marketplace.models.common.PublishReleaseRequest;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppRelease;
import rw.misic.parkingmanager.marketplace.service.common.MarketplaceService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

@RestController
@RequestMapping("/application")
@Tag(name = "Marketplace", description = "Mobile version control — checkUpdate + release admin")
public class MarketplaceController {

    private final MarketplaceService service;

    public MarketplaceController(MarketplaceService service) {
        this.service = service;
    }

    /**
     * Public endpoint — no auth. Mobile apps hit this on launch (and periodically) with their
     * current versionCode; the server replies with whether a newer build exists, whether it's
     * mandatory, and where to download it. Shape mirrors the legacy MarketPlace API that today's
     * clients already parse (booleans serialised as strings).
     */
    @Operation(summary = "Check whether the mobile app has a newer release available")
    @GetMapping("/checkUpdate")
    public CheckUpdateResponse checkUpdate(
            @RequestParam("appName") String appName,
            @RequestParam("packageName") String packageName,
            @RequestParam("countryCode") String countryCode,
            @RequestParam("versionCode") int versionCode,
            @RequestParam(value = "versionName", required = false) String versionName,
            @RequestParam(value = "SERIAL_NUMBER", required = false) String serialNumber
    ) {
        return service.checkUpdate(appName, packageName, countryCode,
                versionCode, versionName, serialNumber);
    }

    @Operation(summary = "Publish a new app release")
    @RequiresValidToken
    @PostMapping("/release")
    public ApiResponse<AppRelease> publish(@Valid @RequestBody PublishReleaseRequest request) {
        return ApiResponse.ok(service.publish(request), "released");
    }

    @Operation(summary = "Enable a release")
    @RequiresValidToken
    @PatchMapping("/release/{id}/enable")
    public ApiResponse<AppRelease> enable(@PathVariable String id) {
        return ApiResponse.ok(service.setEnabled(id, true), "enabled");
    }

    @Operation(summary = "Disable a release")
    @RequiresValidToken
    @PatchMapping("/release/{id}/disable")
    public ApiResponse<AppRelease> disable(@PathVariable String id) {
        return ApiResponse.ok(service.setEnabled(id, false), "disabled");
    }

    @Operation(summary = "Get a release by id")
    @RequiresValidToken
    @GetMapping("/release/{id}")
    public ApiResponse<AppRelease> getById(@PathVariable String id) {
        return ApiResponse.ok(service.getById(id));
    }

    @Operation(summary = "Filter releases")
    @RequiresValidToken
    @PostMapping("/release/filter")
    public ApiResponse<PageResponse<AppRelease>> filter(@RequestBody FilterRequest filter) {
        return ApiResponse.ok(service.filter(filter));
    }

    @Operation(summary = "Back-office — effective release for a tuple",
            description = "Dry-run of the checkUpdate resolver. Returns the release row that " +
                    "mobile would currently see as 'latest' for the (appName, packageName, " +
                    "countryCode) tuple. Null when none exists. Use to verify an unpublish / " +
                    "rollback landed the way ops expected without pushing a device request.")
    @RequiresValidToken
    @GetMapping("/release/effective")
    public ApiResponse<AppRelease> effective(
            @RequestParam("appName") String appName,
            @RequestParam("packageName") String packageName,
            @RequestParam("countryCode") String countryCode
    ) {
        return ApiResponse.ok(service.effective(appName, packageName, countryCode));
    }

    @Operation(summary = "Back-office — attach or detach a support row to a release",
            description = "`supportId` empty / omitted clears the pin. The link is optional " +
                    "and can be added or removed any time without re-publishing.")
    @RequiresValidToken
    @PatchMapping("/release/{id}/support")
    public ApiResponse<AppRelease> setSupport(
            @PathVariable String id,
            @RequestParam(value = "supportId", required = false) String supportId
    ) {
        return ApiResponse.ok(service.setSupport(id, supportId),
                (supportId == null || supportId.isBlank()) ? "support-cleared" : "support-set");
    }

    @Operation(summary = "Back-office — rollback the current latest release",
            description = "Disables the currently highest-enabled release for the tuple so the " +
                    "next-highest-enabled becomes effective (or null when none remains). " +
                    "Returns the new effective release. Idempotent-ish: calling repeatedly " +
                    "walks back the version history one step at a time.")
    @RequiresValidToken
    @PostMapping("/release/rollback")
    public ApiResponse<AppRelease> rollback(
            @RequestParam("appName") String appName,
            @RequestParam("packageName") String packageName,
            @RequestParam("countryCode") String countryCode
    ) {
        return ApiResponse.ok(service.rollback(appName, packageName, countryCode), "rolled-back");
    }
}
