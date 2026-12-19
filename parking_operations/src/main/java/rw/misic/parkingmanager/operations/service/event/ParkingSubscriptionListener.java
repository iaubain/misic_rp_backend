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
 * Persists {@code parking.ops.subscription} results onto the parking log. Mirrors
 * {@link ParkingBalanceListener} — one tiny write per event, failure is fire-and-forget.
 */
@Component
public class ParkingSubscriptionListener implements DomainEventHandler<ParkingSubscriptionFetchedEvent> {

    private static final Logger log = LoggerFactory.getLogger(ParkingSubscriptionListener.class);

    private final ParkingLogWriteRepository writeRepo;

    public ParkingSubscriptionListener(ParkingLogWriteRepository writeRepo) {
        this.writeRepo = writeRepo;
    }

    @Override public Set<String> acceptedTypes() { return Set.of("parking.ops.subscription"); }
    @Override public Class<ParkingSubscriptionFetchedEvent> payloadType() { return ParkingSubscriptionFetchedEvent.class; }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void handle(DomainEvent<ParkingSubscriptionFetchedEvent> event) {
        ParkingSubscriptionFetchedEvent p = event.data();
        if (p == null) return;
        ParkingLog pl = writeRepo.findById(p.parkingLogId()).orElse(null);
        if (pl == null) return;

        if (!p.success()) {
            log.warn("subscription inquiry failed for log {} plate {}: {} {}",
                    p.parkingLogId(), p.vehicleNumberPlate(), p.errorCode(), p.errorMessage());
            // Stamp fetchedAt even on failure so the "we tried" window is visible, but don't
            // overwrite subscription with null — a prior successful fetch should win.
            pl.setSubscriptionFetchedAt(new Date());
            writeRepo.save(pl);
            return;
        }
        if (p.subscription() == null || p.subscription().isNull()) {
            pl.setSubscriptionFetchedAt(new Date());
            writeRepo.save(pl);
            return;
        }

        pl.setSubscription(p.subscription());
        pl.setSubscriptionFetchedAt(new Date());
        writeRepo.save(pl);
        log.info("subscription for log {} plate {} stored (active now = {})",
                pl.getId(), pl.getVehicleNumberPlate(), pl.hasActiveSubscription());
    }
}
