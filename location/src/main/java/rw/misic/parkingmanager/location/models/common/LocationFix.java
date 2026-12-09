package rw.misic.parkingmanager.location.models.common;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.Date;
import java.util.Map;

/**
 * A single GPS fix. {@code longitude} + {@code latitude} are required; {@code speed},
 * {@code capturedAt} and anything under {@code other} are optional — {@code other} is a
 * free-form map so the mobile can add signals (bearing, accuracy, altitude, provider, …)
 * without a schema change.
 *
 * @param capturedAt the mobile's own fix timestamp. Needed when the client buffers fixes
 *                   offline and flushes via {@code /location/batch} — the server stores
 *                   this alongside its own {@code createdDate} so dashboards show "when
 *                   the fix was taken" vs "when it arrived".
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

        @Schema(description = "Mobile's capture timestamp (ISO-8601). Optional; falls back to persist time.",
                example = "2026-12-09T10:45:12.034Z")
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        Date capturedAt,

        @Schema(description = "Free-form bag of signals the mobile wants to record alongside the fix.",
                example = "{\"accuracy\":8,\"bearing\":275,\"altitude\":1480,\"provider\":\"gps\"}")
        Map<String, Object> other
) {
}
