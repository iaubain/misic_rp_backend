package rw.misic.parkingmanager.integrations.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationCallLog;
import rw.misic.parkingmanager.integrations.repository.read.parking_manager.IntegrationCallLogReadRepository;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Map;

/** Read-only view of the executor's audit log. */
@RestController
@RequestMapping("/api/v1/integrations/callLog")
@Tag(name = "IntegrationCallLog", description = "Integration call audit log — read-only")
public class IntegrationCallLogController {

    private final IntegrationCallLogReadRepository readRepo;

    public IntegrationCallLogController(IntegrationCallLogReadRepository readRepo) { this.readRepo = readRepo; }

    @Operation(summary = "Get a log row by id")
    @GetMapping("/{id}")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ApiResponse<IntegrationCallLog> getById(@RequestHeader Map<String, String> h, @PathVariable String id) {
        return ApiResponse.ok(readRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("IntegrationCallLog", id)));
    }

    @Operation(summary = "Filter log rows (empty body returns all)")
    @PostMapping("/filter")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ApiResponse<PageResponse<IntegrationCallLog>> filter(@RequestHeader Map<String, String> h, @RequestBody FilterRequest f) {
        return ApiResponse.ok(readRepo.filter(f));
    }
}
