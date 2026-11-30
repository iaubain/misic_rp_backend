package rw.misic.parkingmanager.tariff.service.common;

import rw.misic.parkingmanager.tariff.models.common.TariffDto;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface TariffService extends CrudService<Tariff, String, TariffDto> {
}
