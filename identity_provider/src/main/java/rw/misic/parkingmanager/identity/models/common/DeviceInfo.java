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
        String sessionStatus,

        @Schema(description = "OS-level power mode. SAVER = device is in battery-saver; server "
                + "suppresses the LOCATION_PROBE for that session's next cycle.",
                allowableValues = {"NORMAL", "SAVER"},
                example = "NORMAL")
        String powerMode,

        @Schema(description = "Current battery level as a 0..100 percentage. Useful for the "
                + "\"device about to die\" operational signal; server stores as-is, no enforcement.",
                example = "68", minimum = "0", maximum = "100")
        Integer batteryLevel,

        @Schema(description = "Current network class. Free-form; suggested values: WIFI, "
                + "CELLULAR, CELLULAR_4G, CELLULAR_3G, CELLULAR_2G, ETHERNET, OFFLINE, UNKNOWN.",
                example = "CELLULAR_4G")
        String networkStatus
) {
}
