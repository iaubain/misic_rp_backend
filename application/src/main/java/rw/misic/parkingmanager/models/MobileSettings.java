package rw.misic.parkingmanager.models;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Date;
import java.util.List;

/**
 * One-shot view of the server-side knobs that influence how the mobile should behave. Designed
 * to be fetched on launch (public, unauthenticated) and cached for the session.
 *
 * <p>Deliberately excludes administrative / infrastructure settings — anything about cron
 * cadences, retry queue limits, scanner wiring, database tuning etc. stays server-side.
 */
@Schema(description = "Coordination settings the mobile needs from the backend.")
public record MobileSettings(
        AuthBlock        auth,
        InspectionBlock  inspection,
        LocationBlock    location,
        PaymentBlock     payment,
        FilemanagerBlock filemanager,
        Date             generatedAt
) {

    @Schema(description = "Token lifetimes — schedule silent refresh ~0.8× accessTokenTtlMinutes.")
    public record AuthBlock(
            int accessTokenTtlMinutes,
            int refreshTokenTtlMinutes
    ) {}

    @Schema(description = "Inspection timings — governs the countdown shown to the conductor.")
    public record InspectionBlock(
            /* How long after the inspection appears before the server auto-closes it.
             * The mobile shows a visible countdown and nudges the user before expiry. */
            int intervalMinutes,
            /* How long after park-in before the first inspection is raised. */
            int dueMinutes,
            /* VERIFICATION_REQUIRED auto-resolve window. */
            int verificationTimeoutMinutes
    ) {}

    @Schema(description = "Location-fix cadence hints + batch cap + server probe threshold.")
    public record LocationBlock(
            int maxFixesPerBatch,
            int probeStaleMinutes,
            CadenceProfile shiftBackground,
            CadenceProfile dispatchActive
    ) {
        public record CadenceProfile(
                int periodSeconds,
                int minMoveMeters,
                int maxSilenceMinutes
        ) {}
    }

    @Schema(description = "Payment timings.")
    public record PaymentBlock(
            int statusCheckEverySeconds,
            int reconEveryMillis
    ) {}

    @Schema(description = "File upload limits.")
    public record FilemanagerBlock(
            long maxUploadBytes,
            int maxConcurrentUploadsPerUser,
            List<String> allowMimes
    ) {}
}
