package rw.misic.parkingmanager.tariff.models.common;

import tools.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VehicleTypeDto(
        @NotBlank(message = "name is required")
        @Size(min = 2, max = 120)
        @Schema(example = "moto_bicycle")
        String name,

        @Size(max = 120)
        @Schema(example = "Moto", description = "Display alias; not unique")
        String alias,

        @Size(max = 500)
        @Schema(example = "Standard passenger car")
        String description,

        @Schema(description = "Free-form JSON config for this vehicle type")
        JsonNode config
) {
}
