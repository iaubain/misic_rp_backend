package rw.misic.parkingmanager.identity.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AuthenticateRequest(
        @NotBlank(message = "phoneNumber is required")
        @Schema(example = "0785534672")
        String phoneNumber,

        @NotBlank(message = "pin is required")
        @Schema(example = "0000")
        String pin,

        @NotNull(message = "device is required")
        @Valid
        DeviceInfo device
) {
}
