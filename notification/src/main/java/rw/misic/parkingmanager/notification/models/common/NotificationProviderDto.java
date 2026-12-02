package rw.misic.parkingmanager.notification.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import tools.jackson.databind.JsonNode;

public record NotificationProviderDto(
        @NotBlank(message = "name is required")
        @Size(max = 120)
        @Schema(example = "smtp-primary")
        String name,

        @NotNull(message = "kind is required")
        @Schema(example = "EMAIL")
        NotificationKind kind,

        @Schema(example = "false", description = "Disabled by default; flip via PATCH when ready")
        Boolean enabled,

        @Schema(example = "1", description = "Lower cycles earlier in round-robin; nullable")
        Integer priority,

        @Schema(description = "Per-kind JSON configuration (host/port/credentials for EMAIL, projectId/serviceAccountJson for FIREBASE, bootstrapServers/topic for KAFKA)")
        JsonNode configuration
) {
}
