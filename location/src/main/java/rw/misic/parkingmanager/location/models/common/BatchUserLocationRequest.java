package rw.misic.parkingmanager.location.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import rw.misic.parkingmanager.identity.models.common.DeviceInfo;

import java.util.List;

/**
 * Payload for {@code POST /api/v1/location/batch} — up to {@code N} fixes in one call so
 * the mobile can flush an offline buffer without waking the radio per fix. {@code device}
 * carries the snapshot at the time of the flush (not per-fix); the mobile's capture time
 * for each individual fix goes in {@link LocationFix#capturedAt}.
 *
 * <p>Size limit is enforced server-side via {@code @Size(min=1, max=N)}; the
 * configured maximum lives in {@code location.batch.max-fixes} (default 50).
 */
@Schema(description = "Batch of GPS fixes for the current session.")
public record BatchUserLocationRequest(
        @Valid
        DeviceInfo device,

        @NotNull(message = "fixes is required")
        @NotEmpty(message = "fixes must contain at least one entry")
        @Size(max = 50, message = "fixes exceeds the maximum batch size")
        @Valid
        List<LocationFix> fixes
) {
}
