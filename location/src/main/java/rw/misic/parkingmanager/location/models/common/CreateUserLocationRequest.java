package rw.misic.parkingmanager.location.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import rw.misic.parkingmanager.identity.models.common.DeviceInfo;

/**
 * Payload for {@code POST /api/v1/location}. {@code deviceSerialNumber} + {@code sessionId}
 * are derived server-side (from the {@code X-Device-Id} header and the bearer token);
 * the body only carries the device snapshot + the fix.
 *
 * @param device   runtime device snapshot — the common {@link DeviceInfo} block plus
 *                 the optional {@code appStatus} / {@code sessionStatus} signals so the
 *                 server can tell e.g. a backgrounded app from a crashed one.
 * @param location the GPS fix — longitude + latitude required, speed + extras optional.
 */
@Schema(description = "A single GPS fix for the current session.")
public record CreateUserLocationRequest(
        @Valid
        DeviceInfo device,

        @NotNull(message = "location is required")
        @Valid
        LocationFix location
) {
}
