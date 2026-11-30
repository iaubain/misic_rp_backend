package rw.misic.parkingmanager.operations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record ParkOutRequest(
        @NotBlank(message = "parkingLogId is required")
        String parkingLogId,

        @NotBlank(message = "parkOutSessionId is required")
        @Schema(description = "UserSession.id of the conductor performing park-out")
        String parkOutSessionId
) {
}
