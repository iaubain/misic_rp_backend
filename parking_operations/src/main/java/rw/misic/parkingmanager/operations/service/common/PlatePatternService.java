package rw.misic.parkingmanager.operations.service.common;

import rw.misic.parkingmanager.operations.models.common.PlatePatternDto;
import rw.misic.parkingmanager.operations.models.database.parking_manager.PlatePattern;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface PlatePatternService extends CrudService<PlatePattern, String, PlatePatternDto> {
}
