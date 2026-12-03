package rw.misic.parkingmanager.operations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record ParkInRequest(
        @NotBlank(message = "vehicleNumberPlate is required")
        @Schema(example = "RAD 123 A")
        String vehicleNumberPlate,

        @Schema(example = "class_1", description = "Must match a VehicleType.name from the tariff module. " +
                "When omitted/blank, the server substitutes the configured default (parking_defaults singleton).")
        String vehicleType,

        @NotBlank(message = "parkInSessionId is required")
        @Schema(description = "UserSession.id of the conductor performing park-in")
        String parkInSessionId,

        @Schema(
                example = "RW",
                description = "ISO 3166-1 alpha-2 country code the plate belongs to. The server looks up the "
                        + "PlatePattern catalog for this country and validates the sanitized plate against "
                        + "its regex list. Pass 'OTHER' or omit to bypass server-side validation (operator "
                        + "discretion — same as mobile-side 'Others' selection)."
        )
        String countryCode
) {
}
