package rw.misic.parkingmanager.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import rw.misic.parkingmanager.notification_util.NotificationUtil;
import rw.misic.parkingmanager.utilities.api.ApiResponse;

import java.util.List;
import java.util.Map;

/**
 * Dev/test-only endpoint. Mirrors {@link NotificationUtil} 1:1 over HTTP so QA can
 * fire events without a producing module. Disabled by default — enable via
 * {@code NOTIFICATION_DISPATCH_API_ENABLED=true}.
 */
@RestController
@RequestMapping("/api/v1/notification/dispatch")
@ConditionalOnProperty(prefix = "notification.dispatch-api", name = "enabled", havingValue = "true")
@Tag(name = "NotificationDispatch", description = "Test harness — bypasses no logic, just publishes the same event other modules fire")
public class NotificationDispatchController {

    private final NotificationUtil notificationUtil;

    public NotificationDispatchController(NotificationUtil notificationUtil) {
        this.notificationUtil = notificationUtil;
    }

    @Operation(summary = "Fire a notification event (templated or custom)")
    @PostMapping
    public ApiResponse<Void> dispatch(@Valid @RequestBody DispatchRequest req) {
        if (req.customKinds() != null && !req.customKinds().isEmpty()) {
            notificationUtil.sendCustom(req.customKinds(), req.destination(), req.userId(),
                    req.customSubject(), req.customBody());
        } else {
            notificationUtil.sendTemplated(req.templateName(), req.destination(), req.userId(), req.templateValues());
        }
        return ApiResponse.ok(null, "dispatched");
    }

    public record DispatchRequest(
            @NotBlank String templateName,
            @NotBlank String destination,
            String userId,
            Map<String, String> templateValues,
            List<NotificationKind> customKinds,
            String customSubject,
            String customBody
    ) {
    }
}
