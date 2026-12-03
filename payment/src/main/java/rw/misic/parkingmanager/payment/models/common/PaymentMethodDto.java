package rw.misic.parkingmanager.payment.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record PaymentMethodDto(
        @NotBlank String name,
        @NotNull  PaymentKind kind,
        @Schema(description = "Integration template name; nullable for CASH / internal methods") String integrationTemplate,
        Boolean enabled,
        Integer priority,
        @NotNull  @Schema(description = "JSON array of FormField") JsonNode formConfig,
        @Schema(description = "{outputKey: jsonPath}") JsonNode responseMapping
) {
}
