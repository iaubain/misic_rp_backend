package rw.misic.parkingmanager.location.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;

/**
 * Response for both {@code POST /api/v1/location} and {@code POST /api/v1/location/batch}.
 *
 * @param created how many rows the server persisted this call
 * @param latest  the newest persisted row (full {@link UserLocation}); for the single-fix
 *                endpoint this is the row that was just created.
 * @param cadence directive the mobile uses to schedule its next post
 */
@Schema(description = "Location create envelope — created count + newest persisted row + the cadence the mobile should honor next.")
public record LocationCreateResponse(
        int             created,
        UserLocation    latest,
        LocationCadence cadence
) {
}
