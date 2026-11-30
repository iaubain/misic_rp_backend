package rw.misic.parkingmanager.operations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record ParkInRequest(
        @NotBlank(message = "vehicleNumberPlate is required")
        @Schema(example = "RAD 123 A")
        String vehicleNumberPlate,

        @NotBlank(message = "vehicleType is required")
        @Schema(example = "class_1", description = "Must match a VehicleType.name from the tariff module")
        String vehicleType,

        @NotBlank(message = "parkInSessionId is required")
        @Schema(description = "UserSession.id of the conductor performing park-in")
        String parkInSessionId
) {
}
