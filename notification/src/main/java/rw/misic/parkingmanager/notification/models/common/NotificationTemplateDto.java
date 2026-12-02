package rw.misic.parkingmanager.notification.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record NotificationTemplateDto(
        @NotBlank(message = "name is required")
        @Size(max = 120)
        @Schema(example = "inspection",
                description = "Reserved: 'template-custom' bypasses persistence and is handled inline")
        String name,

        @Size(max = 500)
        @Schema(example = "Inspection due at ${zone}",
                description = "Optional. Used as email subject / FCM notification title. May contain ${placeholder} tokens")
        String subject,

        @Schema(example = "Hello ${name}, vehicle ${plate} needs an inspection",
                description = "May contain ${placeholder} tokens substituted from templateValues at send time. Nullable for data-only templates.")
        String body,

        @NotNull(message = "kinds is required")
        @Schema(example = "[\"FIREBASE\",\"KAFKA\"]",
                description = "JSON array of NotificationKind values this template fans out to")
        JsonNode kinds,

        @Schema(example = "{\"priority\":\"HIGH\",\"ttl\":\"86400s\",\"data\":{\"event_id\":\"${eventId}\"}}",
                description = "Kind-specific extras (FCM priority/ttl/data map, etc.). Placeholders inside values are rendered.")
        JsonNode metadata,

        @Schema(example = "true")
        Boolean enabled
) {
}
