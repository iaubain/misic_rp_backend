package rw.misic.parkingmanager.operations.service.common;

import rw.misic.parkingmanager.operations.models.common.ParkInRequest;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

public interface ParkingLogService {

    /** {@code sessionId} comes from the caller's bearer token — never from the request body. */
    ParkingLog parkIn(RequestBaseData ctx, ParkInRequest request, String sessionId);

    /** {@code sessionId} comes from the caller's bearer token. */
    ParkingLog parkOut(RequestBaseData ctx, String parkingLogId, String sessionId);

    ParkingLog getById(RequestBaseData ctx, String id);

    PageResponse<ParkingLog> filter(RequestBaseData ctx, FilterRequest filter);
}
