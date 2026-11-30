package rw.misic.parkingmanager.identity.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record DeviceInfo(
        @NotBlank(message = "device.id is required")
        @Schema(example = "andr_uid")
        String id,

        @Schema(example = "v29")
        String appVersion,

        @Schema(example = "Android 16")
        String deviceOs
) {
}
