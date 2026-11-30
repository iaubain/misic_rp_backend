package rw.misic.parkingmanager.tariff.service.common;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.tariff.models.common.VehicleTypeDto;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.VehicleTypeReadRepository;
import rw.misic.parkingmanager.tariff.repository.write.parking_manager.VehicleTypeWriteRepository;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;

@Service
public class VehicleTypeServiceImpl
        extends AbstractCrudService<VehicleType, String, VehicleTypeDto>
        implements VehicleTypeService {

    public VehicleTypeServiceImpl(
            VehicleTypeWriteRepository writeRepo,
            VehicleTypeReadRepository readRepo
    ) {
        super(writeRepo, readRepo, readRepo);
    }

    @Override
    protected VehicleType toEntity(VehicleTypeDto request) {
        VehicleType vt = new VehicleType();
        vt.setName(request.name());
        vt.setAlias(request.alias());
        vt.setDescription(request.description());
        vt.setConfig(request.config());
        return vt;
    }

    @Override
    protected void applyUpdate(VehicleType existing, VehicleTypeDto request) {
        if (request.name() != null) existing.setName(request.name());
        if (request.alias() != null) existing.setAlias(request.alias());
        if (request.description() != null) existing.setDescription(request.description());
        if (request.config() != null) existing.setConfig(request.config());
    }

    @Override
    protected String entityName() {
        return "VehicleType";
    }
}
