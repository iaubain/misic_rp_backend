package rw.misic.parkingmanager.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationMessageLogReadRepository;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Map;

/**
 * Read-only view of the message log — messages are owned by the event listener,
 * never created through HTTP.
 */
@RestController
@RequestMapping("/api/v1/notification/message")
@Tag(name = "NotificationMessage", description = "Live message log (pre-archive). Read-only.")
public class NotificationMessageController {

    private final NotificationMessageLogReadRepository readRepo;

    public NotificationMessageController(NotificationMessageLogReadRepository readRepo) {
        this.readRepo = readRepo;
    }

    @Operation(summary = "Get a message log row by id")
    @GetMapping("/{id}")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ApiResponse<NotificationMessageLog> getById(
            @RequestHeader Map<String, String> headers,
            @PathVariable String id
    ) {
        return ApiResponse.ok(readRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("NotificationMessageLog", id)));
    }

    @Operation(summary = "Filter the message log (empty body returns all)")
    @PostMapping("/filter")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ApiResponse<PageResponse<NotificationMessageLog>> filter(
            @RequestHeader Map<String, String> headers,
            @RequestBody FilterRequest filter
    ) {
        return ApiResponse.ok(readRepo.filter(filter));
    }
}
