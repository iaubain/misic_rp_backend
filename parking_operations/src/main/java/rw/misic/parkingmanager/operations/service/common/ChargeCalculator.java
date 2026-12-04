package rw.misic.parkingmanager.operations.service.common;

import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.utilities.UtilIdGenerator;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.concurrent.TimeUnit;

/**
 * Pure compute step for parking charges — shared by {@code ParkingLogServiceImpl.parkOut}
 * (synchronous, so the response carries the amount) and {@code ChargeCalculationListener}
 * (async recon + inspection-driven park-outs).
 *
 * <p>Idempotent: skips when {@code parkingChargeId} is already set. Safe to call multiple
 * times on the same entity without double-charging.
 */
@Component
public class ChargeCalculator {

    private static final Logger log = LoggerFactory.getLogger(ChargeCalculator.class);

    /**
     * Compute units + charges + a fresh charge id on the given parking log when they haven't
     * been computed yet. Returns {@code true} when the entity was stamped, {@code false} when
     * the call was a no-op.
     */
    public boolean applyIfMissing(ParkingLog pl) {
        if (pl == null || pl.getParkInTime() == null || pl.getParkOutTime() == null) return false;
        if (pl.getParkingChargeId() != null && !pl.getParkingChargeId().isBlank()) return false;

        long millis = pl.getParkOutTime().getTime() - pl.getParkInTime().getTime();
        int units = (int) Math.max(1L, TimeUnit.MILLISECONDS.toHours(millis)
                + (millis % TimeUnit.HOURS.toMillis(1) == 0 ? 0 : 1));

        Hibernate.initialize(pl.getVehicleTariffType());
        BigDecimal rate = resolveFixedCharge(pl.getVehicleTariffType());
        BigDecimal charges = rate.multiply(BigDecimal.valueOf(units)).setScale(2, RoundingMode.HALF_UP);

        pl.setParkUnitSpent(units);
        pl.setParkingCharges(charges);
        pl.setParkingChargeId(UtilIdGenerator.generateUUID());
        log.info("charges for log {}: units={} charges={}", pl.getId(), units, charges);
        return true;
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
