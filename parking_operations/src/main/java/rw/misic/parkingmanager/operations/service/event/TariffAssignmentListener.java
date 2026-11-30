package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.TariffReadRepository;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.VehicleTypeReadRepository;

import java.util.List;

/**
 * Attaches a Tariff to a freshly created parking log, resolving it from the vehicleType name.
 */
@Component
public class TariffAssignmentListener {

    private static final Logger log = LoggerFactory.getLogger(TariffAssignmentListener.class);

    private final ParkingLogReadRepository parkingLogReadRepo;
    private final ParkingLogWriteRepository parkingLogWriteRepo;
    private final VehicleTypeReadRepository vehicleTypeReadRepo;
    private final TariffReadRepository tariffReadRepo;
    private final ApplicationEventPublisher events;

    public TariffAssignmentListener(
            ParkingLogReadRepository parkingLogReadRepo,
            ParkingLogWriteRepository parkingLogWriteRepo,
            VehicleTypeReadRepository vehicleTypeReadRepo,
            TariffReadRepository tariffReadRepo,
            ApplicationEventPublisher events
    ) {
        this.parkingLogReadRepo = parkingLogReadRepo;
        this.parkingLogWriteRepo = parkingLogWriteRepo;
        this.vehicleTypeReadRepo = vehicleTypeReadRepo;
        this.tariffReadRepo = tariffReadRepo;
        this.events = events;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW, transactionManager = "parkingManagerWriteTransactionManager")
    public void on(ParkInInitiatedEvent event) {
        VehicleType vt = vehicleTypeReadRepo.findByName(event.vehicleType()).orElse(null);
        if (vt == null) {
            log.warn("ParkInInitiated[{}]: no VehicleType with name '{}' — tariff left unassigned",
                    event.parkingLogId(), event.vehicleType());
            return;
        }
        List<Tariff> tariffs = tariffReadRepo.findAllByVehicleType_Id(vt.getId());
        if (tariffs.isEmpty()) {
            log.warn("ParkInInitiated[{}]: no Tariff for VehicleType '{}' — tariff left unassigned",
                    event.parkingLogId(), event.vehicleType());
            return;
        }
        Tariff tariff = tariffs.getFirst();
        ParkingLog pl = parkingLogReadRepo.findById(event.parkingLogId()).orElse(null);
        if (pl == null) return;
        pl.setVehicleTariffType(tariff);
        parkingLogWriteRepo.save(pl);
        events.publishEvent(new TariffAssignedEvent(pl.getId(), tariff.getId()));
        log.info("ParkInInitiated[{}]: tariff {} attached", pl.getId(), tariff.getId());
    }
}
