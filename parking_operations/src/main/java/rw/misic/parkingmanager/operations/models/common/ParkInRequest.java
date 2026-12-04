package rw.misic.parkingmanager.operations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * Park-in payload. The session that performs the action is always resolved from the bearer
 * token — clients MUST NOT pass it in the body.
 */
public record ParkInRequest(
        @NotBlank(message = "vehicleNumberPlate is required")
        @Schema(example = "RAD 123 A")
        String vehicleNumberPlate,

        @Schema(example = "class_1",
                description = "Only honoured when parking_defaults.vehicle_type_provenance = UI_PROVIDED. " +
                        "Under BACKEND_PROVIDED the server will substitute the configured default / future upstream lookup. " +
                        "Omit to let the server fill in.")
        String vehicleType,

        @Schema(example = "RW",
                description = "ISO 3166-1 alpha-2 country code the plate belongs to. The server looks up the " +
                        "PlatePattern catalog for this country and validates the sanitized plate against its regex list. " +
                        "Pass 'OTHER' or omit to bypass server-side validation (operator discretion).")
        String countryCode
) {
}
