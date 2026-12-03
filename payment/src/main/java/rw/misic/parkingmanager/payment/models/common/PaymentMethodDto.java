package rw.misic.parkingmanager.payment.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record PaymentMethodDto(
        @NotBlank String name,
        @Schema(example = "MTN MoMo", description = "Display label for the UI picker")
        String alias,
        @Schema(description = "Base64 (typically data:image/svg+xml;base64,…) small icon for inline rendering")
        String icon,
        @NotNull  PaymentKind kind,
        @Schema(description = "Integration template name; nullable for CASH / internal methods") String integrationTemplate,
        Boolean enabled,
        Integer priority,
        @NotNull  @Schema(description = "JSON array of FormField") JsonNode formConfig,
        @Schema(description = "{outputKey: jsonPath}") JsonNode responseMapping,
        @Schema(description = "Callback classification. {successStatusCodes:[…], errorMappings:[…]}")
        JsonNode callbackMapping,
        @Schema(description = "Integration template to poll while PENDING_UPSTREAM. Null = no status-check support.")
        String checkStatusTemplate,
        @Schema(description = "{maxRetries, initialWaitMs, backoffMultiplier, maxWaitMs}")
        JsonNode checkStatusConfig
) {
}
