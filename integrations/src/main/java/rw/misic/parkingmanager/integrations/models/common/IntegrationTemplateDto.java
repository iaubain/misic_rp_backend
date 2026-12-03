package rw.misic.parkingmanager.integrations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.JsonNode;

public record IntegrationTemplateDto(
        @NotBlank String name,
        @NotBlank @Schema(example = "POST") String method,
        @NotBlank @Schema(example = "https://api.example.com/v1/resource/${id}") String urlTemplate,
        @Schema(description = "Header-name → value (placeholder-bearing)") JsonNode headers,
        @Schema(example = "application/json") String bodyContentType,
        @Schema(description = "JSON template (placeholder-bearing) — null for no body") JsonNode bodyTemplate,
        @Schema(description = "Name of an AuthProvider; null = no auth") String authProviderName,
        @Schema(example = "30000") Long timeoutMs,
        @Schema(description = "{maxAttempts,initialBackoffMs,backoffMultiplier,maxBackoffMs," +
                "retryableStatusCodes,retryOnIoError}") JsonNode retry,
        @Schema(description = "{expectedStatus:[…], bodyConditions:[{path,op,value}]}")
        JsonNode successCriteria,
        @Schema(description = "[{path,code,message,permanent}] — first match wins") JsonNode errorMapping,
        @Schema(description = "{outputKey: jsonPath, …}") JsonNode responseMapping,
        @Schema(description = "JSON array of header/body keys to redact in the log") JsonNode redactKeys,
        Boolean enabled
) {
}
