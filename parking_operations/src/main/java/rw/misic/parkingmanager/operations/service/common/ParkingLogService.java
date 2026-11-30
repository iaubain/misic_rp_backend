package rw.misic.parkingmanager.operations.service.common;

import rw.misic.parkingmanager.operations.models.common.ParkInRequest;
import rw.misic.parkingmanager.operations.models.common.ParkOutRequest;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

public interface ParkingLogService {

    ParkingLog parkIn(RequestBaseData ctx, ParkInRequest request);

    ParkingLog parkOut(RequestBaseData ctx, ParkOutRequest request);

    ParkingLog getById(RequestBaseData ctx, String id);

    PageResponse<ParkingLog> filter(RequestBaseData ctx, FilterRequest filter);
}
