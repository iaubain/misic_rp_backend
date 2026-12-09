package rw.misic.parkingmanager.location.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * A single GPS fix. {@code longitude} + {@code latitude} are required; {@code speed}
 * and anything under {@code other} are optional — {@code other} is a free-form map so
 * the mobile can add signals (bearing, accuracy, altitude, provider, …) without a
 * schema change.
 */
@Schema(description = "A single GPS fix. Only longitude + latitude are required.")
public record LocationFix(
        @NotNull(message = "location.longitude is required")
        @Schema(example = "30.1086")
        Double longitude,

        @NotNull(message = "location.latitude is required")
        @Schema(example = "-1.9538")
        Double latitude,

        @Schema(description = "Ground speed in km/h (or whatever unit the mobile picks; the server stores as-is).",
                example = "42")
        Integer speed,

        @Schema(description = "Free-form bag of signals the mobile wants to record alongside the fix.",
                example = "{\"accuracy\":8,\"bearing\":275,\"altitude\":1480,\"provider\":\"gps\"}")
        Map<String, Object> other
) {
}
