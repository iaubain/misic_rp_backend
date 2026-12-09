package rw.misic.parkingmanager.location.models.common;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Date;

/**
 * Cadence block returned on every {@code /location} and {@code /location/batch} response.
 * The mobile reads the latest values on each echo and reconfigures its posting loop.
 * No separate configuration endpoint — convergence is bounded by the current cadence
 * (≤2-3 min default).
 *
 * <p>Semantics per profile:
 *   <ul>
 *     <li>{@link LocationProfile#SHIFT_BACKGROUND} / {@link LocationProfile#DISPATCH_ACTIVE} —
 *         {@code nextFixAt} = now + cadence seconds; {@code minMoveMeters} & {@code maxSilenceMinutes}
 *         are the mobile's suppression knobs.</li>
 *     <li>{@link LocationProfile#SUSPENDED} — {@code nextFixAt} is null; mobile stops posting.
 *         The probe cycle can still reach it via FCM.</li>
 *   </ul>
 */
@Schema(description = "Cadence directive echoed to the mobile on every location response.")
public record LocationCadence(
        @Schema(example = "SHIFT_BACKGROUND")
        LocationProfile profile,

        @Schema(description = "When the mobile should post the next fix. Null when SUSPENDED.",
                example = "2026-12-09T10:48:30.000+02:00")
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+2")
        Date nextFixAt,

        @Schema(description = "Mobile suppresses a fix when movement since the last post is "
                + "below this many metres. 0 = distance gating off.", example = "20")
        Integer minMoveMeters,

        @Schema(description = "Hard ceiling for the quiet window — the mobile MUST post at "
                + "least one fix within this many minutes regardless of movement, so the probe "
                + "doesn't fire. Null when SUSPENDED.", example = "5")
        Integer maxSilenceMinutes
) {
}
