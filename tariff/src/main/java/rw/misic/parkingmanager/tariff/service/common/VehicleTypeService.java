package rw.misic.parkingmanager.tariff.service.common;

import rw.misic.parkingmanager.tariff.models.common.VehicleTypeDto;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface VehicleTypeService extends CrudService<VehicleType, String, VehicleTypeDto> {
}
