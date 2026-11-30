package rw.misic.parkingmanager.operations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record PlatePatternDto(
        @NotBlank(message = "country is required")
        @Size(max = 120)
        @Schema(example = "Rwanda")
        String country,

        @NotBlank(message = "countryCode is required")
        @Size(min = 2, max = 8)
        @Schema(example = "RW", description = "ISO 3166-1 alpha-2 (or 'OTHER' sentinel)")
        String countryCode,

        @Size(max = 64)
        @Schema(example = "ic_rwanda", description = "Bundled drawable name without extension")
        String flagLocal,

        @Size(max = 500)
        @Schema(example = "https://cdn.misic.rw/flags/rw.png", description = "Optional remote flag; local takes precedence")
        String flagUrl,

        @Schema(description = "JSON array of Java-flavor regex strings (OR-joined at the client)",
                example = "[\"^R[A-C][A-Z][0-9]{3}[A-Z]$\",\"^RNP[0-9]{3}[A-Z]$\"]")
        JsonNode patterns,

        @Schema(example = "1", description = "Stable sort for the country-selector dropdown")
        Integer sortOrder
) {
}
