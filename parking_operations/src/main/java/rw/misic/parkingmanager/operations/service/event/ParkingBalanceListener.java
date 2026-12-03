package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;

import java.util.Date;
import java.util.Set;

/**
 * Applies the balance fetched by {@code misic-get-vehicle-debt} to the parking log. On
 * failure, the row is left at its default (0) — upstream outage shouldn't block the
 * park-in flow. The retry is implicit in the integration template's retry policy.
 */
@Component
public class ParkingBalanceListener implements DomainEventHandler<ParkingBalanceFetchedEvent> {

    private static final Logger log = LoggerFactory.getLogger(ParkingBalanceListener.class);

    private final ParkingLogWriteRepository writeRepo;

    public ParkingBalanceListener(ParkingLogWriteRepository writeRepo) {
        this.writeRepo = writeRepo;
    }

    @Override public Set<String> acceptedTypes() { return Set.of("parking.ops.balance"); }
    @Override public Class<ParkingBalanceFetchedEvent> payloadType() { return ParkingBalanceFetchedEvent.class; }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void handle(DomainEvent<ParkingBalanceFetchedEvent> event) {
        ParkingBalanceFetchedEvent p = event.data();
        if (p == null) return;
        ParkingLog pl = writeRepo.findById(p.parkingLogId()).orElse(null);
        if (pl == null) return;

        if (!p.success()) {
            log.warn("balance fetch failed for log {} plate {}: {} {}",
                    p.parkingLogId(), p.vehicleNumberPlate(), p.errorCode(), p.errorMessage());
            return;
        }
        if (p.existingBalance() == null) return;

        pl.setExistingBalance(p.existingBalance());
        pl.setBalanceFetchedAt(new Date());
        writeRepo.save(pl);
        log.info("balance for log {} plate {} set to {}", pl.getId(), pl.getVehicleNumberPlate(), p.existingBalance());
    }
}
