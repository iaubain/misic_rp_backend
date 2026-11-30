package rw.misic.parkingmanager.tariff.service.common;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.tariff.models.common.TariffDto;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.TariffReadRepository;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.VehicleTypeReadRepository;
import rw.misic.parkingmanager.tariff.repository.write.parking_manager.TariffWriteRepository;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

@Service
public class TariffServiceImpl
        extends AbstractCrudService<Tariff, String, TariffDto>
        implements TariffService {

    private final VehicleTypeReadRepository vehicleTypeReadRepository;

    public TariffServiceImpl(
            TariffWriteRepository writeRepo,
            TariffReadRepository readRepo,
            VehicleTypeReadRepository vehicleTypeReadRepository
    ) {
        super(writeRepo, readRepo, readRepo);
        this.vehicleTypeReadRepository = vehicleTypeReadRepository;
    }

    @Override
    protected Tariff toEntity(TariffDto request) {
        Tariff t = new Tariff();
        t.setVehicleType(requireVehicleType(request.vehicleTypeId()));
        t.setTariffConfig(request.tariffConfig());
        t.setChargeCapConfig(request.chargeCapConfig());
        return t;
    }

    @Override
    protected void applyUpdate(Tariff existing, TariffDto request) {
        if (request.vehicleTypeId() != null
                && (existing.getVehicleType() == null
                || !request.vehicleTypeId().equals(existing.getVehicleType().getId()))) {
            existing.setVehicleType(requireVehicleType(request.vehicleTypeId()));
        }
        if (request.tariffConfig() != null) existing.setTariffConfig(request.tariffConfig());
        if (request.chargeCapConfig() != null) existing.setChargeCapConfig(request.chargeCapConfig());
    }

    @Override
    protected String entityName() {
        return "Tariff";
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PageResponse<Tariff> filter(RequestBaseData ctx, FilterRequest filter) {
        PageResponse<Tariff> page = super.filter(ctx, filter);
        page.getContent().forEach(this::initializeRelations);
        return page;
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public Tariff getById(RequestBaseData ctx, String id) {
        Tariff t = super.getById(ctx, id);
        initializeRelations(t);
        return t;
    }

    private void initializeRelations(Tariff t) {
        if (t.getVehicleType() != null) {
            t.getVehicleType().getName();
        }
    }

    private VehicleType requireVehicleType(String id) {
        return vehicleTypeReadRepository.findById(id)
                .orElseThrow(() -> ApplicationException.badRequest(
                        "VEHICLE_TYPE_NOT_FOUND",
                        "vehicleTypeId does not exist: " + id));
    }
}
