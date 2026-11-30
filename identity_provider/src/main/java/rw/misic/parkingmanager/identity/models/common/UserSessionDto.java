package rw.misic.parkingmanager.identity.models.common;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.JsonNode;

import java.util.Date;

public record UserSessionDto(
        @NotBlank(message = "userId is required")
        @Schema(example = "F1")
        String userId,

        @Schema(example = "fieldagent01", description = "Human-readable username; used for filtering/UI")
        String username,

        @Schema(description = "Deployment JSON: zone / location / supervisor")
        JsonNode deployment,

        @Schema(description = "Profile JSON: id, msisdn, names")
        JsonNode profile,

        @Schema(description = "Role JSON: id, name")
        JsonNode role,

        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+2")
        Date sessionStarts,

        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+2")
        Date sessionEnds,

        @Schema(description = "Whether the session is active; defaults to true on create if omitted")
        Boolean active,

        @Schema(description = "Session tokens JSON: accessToken, refreshToken")
        JsonNode sessionTokens,

        @Schema(description = "Device JSON: id, appVersion, deviceOs")
        JsonNode device
) {
}
