package rw.misic.parkingmanager.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterOperatorInfo;

import java.util.List;

/**
 * Catalog of supported filter operators + their shape metadata. The mobile client can render
 * a filter builder off this single endpoint rather than hard-coding the operator list.
 *
 * <p>Public — no auth required; the information is static and framework-level.
 */
@RestController
@RequestMapping("/api/v1/utilities")
@Tag(name = "Utilities", description = "Framework-level reference endpoints")
public class FilterOperatorController {

    @Operation(summary = "List supported filter operators with UI-rendering metadata")
    @GetMapping("/filterOperators")
    public ApiResponse<List<FilterOperatorInfo>> list() {
        return ApiResponse.ok(FilterOperatorInfo.catalog());
    }
}
