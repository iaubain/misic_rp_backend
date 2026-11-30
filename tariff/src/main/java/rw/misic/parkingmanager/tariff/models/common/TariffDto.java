package rw.misic.parkingmanager.tariff.models.common;

import tools.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record TariffDto(
        @NotBlank(message = "vehicleTypeId is required")
        @Schema(description = "Id of the VehicleType this tariff applies to")
        String vehicleTypeId,

        @NotNull(message = "tariffConfig is required")
        @Schema(description = "Rate schedule JSON (chargeType, fixedCharge, chargeRange[])")
        JsonNode tariffConfig,

        @Schema(description = "Cap schedule JSON (type, maxChargeUnit)")
        JsonNode chargeCapConfig
) {
}
