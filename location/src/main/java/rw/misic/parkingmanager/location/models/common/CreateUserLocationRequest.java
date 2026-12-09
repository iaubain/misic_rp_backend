package rw.misic.parkingmanager.location.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

/**
 * Payload for {@code POST /api/v1/location}. {@code username} + {@code sessionId}
 * are derived server-side from the bearer; the body only carries the fix.
 *
 * @param device   free-form JSON — the mobile sends the same {@code device} block
 *                 it posted at authenticate time ({@code {id, appVersion, deviceOs, ...}}).
 *                 Nullable so a lean mobile can skip it when the device is well-known.
 * @param location free-form JSON — expected
 *                 {@code {"longitude": double, "latitude": double, "speed": int?, "other": {...}}}.
 *                 Required.
 */
@Schema(description = "A single GPS fix for the current session.")
public record CreateUserLocationRequest(
        JsonNode device,
        @NotNull(message = "location is required")
        JsonNode location
) {
}
