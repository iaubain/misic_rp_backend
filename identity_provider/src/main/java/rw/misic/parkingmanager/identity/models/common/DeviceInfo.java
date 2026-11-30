package rw.misic.parkingmanager.identity.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import com.fasterxml.jackson.annotation.JsonProperty;

public record DeviceInfo(
        @NotBlank(message = "device.id is required")
        @Schema(example = "andr_uid")
        String id,

        @Schema(example = "v29")
        String appVersion,

        @Schema(example = "Android 16")
        String deviceOs,

        // Accepted on input (authenticate / session upsert) but hidden from responses — used server-side
        // to push notifications (inspection prompts, async events). Rotated by the client each app start.
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @Schema(example = "fcm_token_abc123", description = "FCM registration token for push notifications (write-only)")
        String firebaseToken
) {
}
