package rw.misic.parkingmanager.operations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
// Spring @RequestBody (above) and Swagger @RequestBody are both imported — we always FQN the Swagger one at the call site.
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.operations.models.common.PlatePatternDto;
import rw.misic.parkingmanager.operations.models.database.parking_manager.PlatePattern;
import rw.misic.parkingmanager.operations.service.common.PlatePatternService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/parkingManager/pattern")
@Tag(name = "PlatePattern", description = "Country-scoped number-plate regex catalog for mobile validation")
public class PlatePatternController {

    private final PlatePatternService service;

    public PlatePatternController(PlatePatternService service) {
        this.service = service;
    }

    @Operation(
            summary = "Create a plate-pattern entry (one country per row)",
            description = "`patterns` is a JSON array of Java-flavor regex strings — anchor with ^/$ and assume "
                    + "uppercase alphanumeric-only input (clients strip whitespace / punctuation before matching)."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
                    description = "Created",
                    content = @Content(schema = @Schema(implementation = PlatePattern.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Validation failed"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "countryCode already registered (CONSTRAINT_VIOLATION)")
    })
    @PostMapping
    public ApiResponse<PlatePattern> create(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody PlatePatternDto request
    ) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(
            summary = "Bulk-create plate-pattern entries",
            description = "All-or-nothing create inside a single transaction; a uniqueness clash on any "
                    + "`countryCode` rolls the whole batch back."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "All rows created"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
                    description = "At least one countryCode already exists; batch rolled back")
    })
    @PostMapping("/batch")
    public ApiResponse<List<PlatePattern>> createBulk(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody List<PlatePatternDto> requests
    ) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(headers), requests));
    }

    @Operation(summary = "Get a plate-pattern entry by id")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Found"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Unknown id")
    })
    @GetMapping("/{id}")
    public ApiResponse<PlatePattern> getById(
            @RequestHeader Map<String, String> headers,
            @Parameter(description = "Plate-pattern entry id") @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(
            summary = "Filter plate-pattern entries",
            description = "An empty body returns the full catalog (paged). Sort by `sortOrder` ASC to mirror "
                    + "the mobile dropdown order. Supports the standard 16 operators from FilterOperator "
                    + "(EQ, NEQ, GT, LT, LIKE, IN, BETWEEN, JSON_EQ, …)."
    )
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "Filter payload. Use `{}` to list everything.",
            content = @Content(mediaType = "application/json",
                    examples = {
                            @ExampleObject(name = "all", value = "{}"),
                            @ExampleObject(name = "byCountry",
                                    value = "{\"filters\":[{\"field\":\"countryCode\",\"operator\":\"EQ\",\"value\":\"RW\"}]}"),
                            @ExampleObject(name = "mobileDropdown",
                                    value = "{\"sort\":[{\"field\":\"sortOrder\",\"direction\":\"ASC\"}]}")
                    })
    )
    @PostMapping("/filter")
    public ApiResponse<PageResponse<PlatePattern>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }

    @Operation(summary = "Replace a plate-pattern entry",
            description = "Full replace — all fields are set to the request values.")
    @PutMapping("/{id}")
    public ApiResponse<PlatePattern> update(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @Valid @RequestBody PlatePatternDto request
    ) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(headers), id, request));
    }

    @Operation(summary = "Partially update a plate-pattern entry",
            description = "Only non-null fields in the request body are applied. Pass `patterns` as a full array to replace it.")
    @PatchMapping("/{id}")
    public ApiResponse<PlatePattern> patch(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @RequestBody Map<String, Object> patches
    ) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(headers), id, patches));
    }

    @Operation(summary = "Soft-delete a plate-pattern entry",
            description = "Stamps `deleted_at`; the row disappears from all read paths but can be recovered manually.")
    @DeleteMapping("/{id}")
    public ApiResponse<PlatePattern> delete(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(headers), id));
    }
}
