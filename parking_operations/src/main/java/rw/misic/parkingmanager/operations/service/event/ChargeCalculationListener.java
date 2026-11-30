package rw.misic.parkingmanager.operations.service.event;

import org.hibernate.Hibernate;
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
import rw.misic.parkingmanager.utilities.UtilIdGenerator;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.concurrent.TimeUnit;

/**
 * Computes units spent + total charge when a park-out is recorded. Simple model:
 * units = hours between park-in and park-out (rounded up). Uses the tariff's
 * {@code fixedCharge} when present; falls back to 0 if no tariff is attached.
 */
@Component
public class ChargeCalculationListener {

    private static final Logger log = LoggerFactory.getLogger(ChargeCalculationListener.class);

    private final ParkingLogReadRepository readRepo;
    private final ParkingLogWriteRepository writeRepo;
    private final ApplicationEventPublisher events;

    public ChargeCalculationListener(
            ParkingLogReadRepository readRepo,
            ParkingLogWriteRepository writeRepo,
            ApplicationEventPublisher events
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.events = events;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW, transactionManager = "parkingManagerWriteTransactionManager")
    public void on(ParkOutInitiatedEvent event) {
        // Fetch via the write repo so the entity is attached to the current write TX's
        // persistence context — Hibernate.initialize then works on its lazy relations.
        ParkingLog pl = writeRepo.findById(event.parkingLogId()).orElse(null);
        if (pl == null || pl.getParkInTime() == null || pl.getParkOutTime() == null) {
            log.warn("ParkOutInitiated[{}]: missing timestamps — charge not computed", event.parkingLogId());
            return;
        }

        long millis = pl.getParkOutTime().getTime() - pl.getParkInTime().getTime();
        int units = (int) Math.max(1L, TimeUnit.MILLISECONDS.toHours(millis) + (millis % TimeUnit.HOURS.toMillis(1) == 0 ? 0 : 1));

        Hibernate.initialize(pl.getVehicleTariffType());
        BigDecimal rate = resolveFixedCharge(pl.getVehicleTariffType());
        BigDecimal charges = rate.multiply(BigDecimal.valueOf(units)).setScale(2, RoundingMode.HALF_UP);

        pl.setParkUnitSpent(units);
        pl.setParkingCharges(charges);
        pl.setParkingChargeId(UtilIdGenerator.generateUUID());
        writeRepo.save(pl);
        events.publishEvent(new ChargeCalculatedEvent(pl.getId(), units, charges));
        log.info("ParkOut[{}]: units={}, charges={}", pl.getId(), units, charges);
    }

    private static BigDecimal resolveFixedCharge(Tariff tariff) {
        if (tariff == null || tariff.getTariffConfig() == null) return BigDecimal.ZERO;
        JsonNode node = tariff.getTariffConfig().get("fixedCharge");
        if (node == null || node.isNull()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(node.asText());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }
}
