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
 * Applies the outcome of {@code misic-record-parking-billing} to the parking log. On success
 * (code 100 or duplicate 101) the row is marked {@code billingRecorded=true}. On failure the
 * error is captured and the pre-archive scheduler will retry once per day until the row is
 * either marked or archived.
 */
@Component
public class ParkingBillingListener implements DomainEventHandler<ParkingBillingRecordedEvent> {

    private static final Logger log = LoggerFactory.getLogger(ParkingBillingListener.class);

    private final ParkingLogWriteRepository writeRepo;

    public ParkingBillingListener(ParkingLogWriteRepository writeRepo) {
        this.writeRepo = writeRepo;
    }

    @Override public Set<String> acceptedTypes() { return Set.of("parking.ops.billing"); }
    @Override public Class<ParkingBillingRecordedEvent> payloadType() { return ParkingBillingRecordedEvent.class; }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void handle(DomainEvent<ParkingBillingRecordedEvent> event) {
        ParkingBillingRecordedEvent p = event.data();
        if (p == null) return;
        ParkingLog pl = writeRepo.findById(p.parkingLogId()).orElse(null);
        if (pl == null) return;

        pl.setBillingUpstreamRef(p.upstreamCode() == null ? p.errorCode() : p.upstreamCode());

        if (p.success()) {
            pl.setBillingRecorded(true);
            pl.setBillingRecordedAt(new Date());
            pl.setBillingLastError(null);
            writeRepo.save(pl);
            log.info("billing recorded for log {} (upstreamCode={}, plate={})",
                    pl.getId(), p.upstreamCode(), pl.getVehicleNumberPlate());
            return;
        }

        pl.setBillingRecorded(false);
        pl.setBillingLastError(truncate(
                (p.errorCode() == null ? "" : p.errorCode() + ": ") +
                        (p.errorMessage() == null ? "unknown" : p.errorMessage()), 1000));
        writeRepo.save(pl);
        log.warn("billing failed for log {} plate {}: {} {}",
                pl.getId(), pl.getVehicleNumberPlate(), p.errorCode(), p.errorMessage());
    }

    private static String truncate(String s, int max) {
        return s == null ? null : (s.length() <= max ? s : s.substring(0, max));
    }
}
