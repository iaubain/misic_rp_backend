package rw.misic.parkingmanager.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.models.MobileSettings;
import rw.misic.parkingmanager.service.MobileSettingsService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;

/**
 * Public settings surface for mobile clients. Returns the subset of server-side knobs that
 * influence how the mobile should behave (token lifetimes, inspection timeouts, location
 * cadence hints, upload limits). Infra knobs (crons, scanner wiring, DB) stay internal.
 *
 * <p>Fetch on launch, cache for the session; no auth required.
 */
@RestController
@RequestMapping("/api/v1/utilities")
@Tag(name = "Utilities", description = "Framework-level reference endpoints")
public class MobileSettingsController {

    private final MobileSettingsService service;

    public MobileSettingsController(MobileSettingsService service) {
        this.service = service;
    }

    @Operation(summary = "Coordination settings the mobile needs from the backend")
    @GetMapping("/mobileSettings")
    public ApiResponse<MobileSettings> get() {
        return ApiResponse.ok(service.snapshot());
    }
}
