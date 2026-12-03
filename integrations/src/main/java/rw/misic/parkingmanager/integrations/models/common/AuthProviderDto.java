package rw.misic.parkingmanager.integrations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record AuthProviderDto(
        @NotBlank @Schema(example = "misic-basic") String name,
        @NotNull  @Schema(example = "BASIC") AuthProviderKind kind,
        @Schema(example = "true") Boolean enabled,
        @Schema(description = "BASIC: {username,password} or {header}. USERNAME_PASSWORD: " +
                "{tokenEndpoint,username,password,tokenPath,tokenType,expiresInPath,cacheKey}")
        JsonNode configuration
) {
}
