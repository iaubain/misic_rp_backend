package rw.misic.parkingmanager.location.service.common;

import rw.misic.parkingmanager.location.models.common.BatchUserLocationRequest;
import rw.misic.parkingmanager.location.models.common.CreateUserLocationRequest;
import rw.misic.parkingmanager.location.models.common.LocationCreateResponse;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

public interface UserLocationService {

    /** Record one fix for the caller. Response carries the row + the cadence the mobile should honor next. */
    LocationCreateResponse create(String sessionId, String deviceSerialNumber, CreateUserLocationRequest request);

    /** Record a batch of fixes. Up to {@code location.batch.max-fixes}. */
    LocationCreateResponse createBatch(String sessionId, String deviceSerialNumber, BatchUserLocationRequest request);

    /** Role-gated query. 403 for roles in {@code location.filter.forbidden-role-ids}. */
    PageResponse<UserLocation> filter(String sessionId, FilterRequest filter);
}
