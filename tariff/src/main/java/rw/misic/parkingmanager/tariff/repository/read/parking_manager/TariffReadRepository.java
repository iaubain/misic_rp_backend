package rw.misic.parkingmanager.tariff.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.List;

@Repository
public interface TariffReadRepository
        extends ReadOnlyRepository<Tariff, String>, FilterableRepository<Tariff> {

    List<Tariff> findAllByVehicleType_Id(String vehicleTypeId);
}
