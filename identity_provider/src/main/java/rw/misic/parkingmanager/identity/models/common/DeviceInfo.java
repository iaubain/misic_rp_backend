package rw.misic.parkingmanager.identity.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Common device-info block the mobile sends on authenticate + location updates.
 *
 * <p>{@code firebaseToken} is write-only (stays on the session, never echoed back).
 * {@code appStatus} / {@code sessionStatus} are optional runtime signals that the
 * location-update flow fills in so we can tell dead devices from idle ones; they
 * are ignored by the auth path.
 */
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
        String firebaseToken,

        @Schema(description = "Android lifecycle hint from the client.",
                allowableValues = {"ACTIVE", "PAUSED", "DESTROYED", "CRASHED"},
                example = "ACTIVE")
        String appStatus,

        @Schema(description = "Client's own view of whether the session is still alive.",
                allowableValues = {"ACTIVE", "EXPIRED"},
                example = "ACTIVE")
        String sessionStatus
) {
}
