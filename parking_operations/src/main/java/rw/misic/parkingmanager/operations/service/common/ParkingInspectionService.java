package rw.misic.parkingmanager.operations.service.common;

import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

public interface ParkingInspectionService {

    ParkingInspectionCall stillInParking(RequestBaseData ctx, String inspectionId);

    ParkingInspectionCall outOfParking(RequestBaseData ctx, String inspectionId);

    ParkingInspectionCall getById(RequestBaseData ctx, String id);

    PageResponse<ParkingInspectionCall> filter(RequestBaseData ctx, FilterRequest filter);
}
