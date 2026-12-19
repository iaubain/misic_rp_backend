package rw.misic.parkingmanager.marketplace.models.common;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record PublishAppSupportRequest(
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 120) String appId,
        @Min(1)                    Integer contentVersion,
        @NotNull                   JsonNode content,
                                   Boolean enabled,
        /** Display order among multiple enabled support rows for the same app. Lower first
         *  (ascending). Null → 0. */
                                   Integer ordering
) {
}
