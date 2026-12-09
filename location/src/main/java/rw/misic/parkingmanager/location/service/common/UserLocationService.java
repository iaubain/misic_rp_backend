package rw.misic.parkingmanager.location.service.common;

import rw.misic.parkingmanager.location.models.common.CreateUserLocationRequest;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

public interface UserLocationService {

    /**
     * Create a single fix. {@code sessionId} comes from the bearer; the
     * {@code deviceSerialNumber} comes from the {@code X-Device-Id} header the
     * mobile already sends on every protected call.
     */
    UserLocation create(String sessionId, String deviceSerialNumber, CreateUserLocationRequest request);

    /**
     * Role-gated filter. The caller's role id (from the session) is checked against
     * {@code location.filter.forbidden-role-ids} — conductors (role 4) are denied by
     * default. Throws {@code 403 LOCATION_FILTER_FORBIDDEN} when the role is on the list.
     */
    PageResponse<UserLocation> filter(String sessionId, FilterRequest filter);
}
