package rw.misic.parkingmanager.identity.controller;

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
import rw.misic.parkingmanager.identity.models.common.UserSessionDto;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.service.common.UserSessionService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/identityProvider/sessions")
@Tag(name = "UserSession", description = "User session lifecycle")
public class UserSessionController {

    private final UserSessionService service;

    public UserSessionController(UserSessionService service) {
        this.service = service;
    }

    @Operation(summary = "Open a user session")
    @PostMapping
    public ApiResponse<UserSession> create(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody UserSessionDto request
    ) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(headers), request));
    }

    @Operation(summary = "Open multiple sessions at once")
    @PostMapping("/batch")
    public ApiResponse<List<UserSession>> createBulk(
            @RequestHeader Map<String, String> headers,
            @Valid @RequestBody List<UserSessionDto> requests
    ) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(headers), requests));
    }

    @Operation(summary = "Get session by id")
    @GetMapping("/{id}")
    public ApiResponse<UserSession> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(
            summary = "Filter sessions",
            description = "Supports dot-notation across simple fields (userId, active, sessionStarts, …)."
    )
    @PostMapping("/filter")
    public ApiResponse<PageResponse<UserSession>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(headers), filter));
    }

    @Operation(summary = "Replace a session record")
    @PutMapping("/{id}")
    public ApiResponse<UserSession> update(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @Valid @RequestBody UserSessionDto request
    ) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(headers), id, request));
    }

    @Operation(summary = "Partially update a session (e.g. refresh tokens, flip active)")
    @PatchMapping("/{id}")
    public ApiResponse<UserSession> patch(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id,
            @RequestBody Map<String, Object> patches
    ) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(headers), id, patches));
    }

    @Operation(summary = "End a session (mark inactive, stamp session_ends)")
    @PostMapping("/{id}/end")
    public ApiResponse<UserSession> endSession(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.endSession(RequestBaseData.fromHeaders(headers), id));
    }

    @Operation(summary = "Soft-delete a session record")
    @DeleteMapping("/{id}")
    public ApiResponse<UserSession> delete(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(headers), id));
    }
}
