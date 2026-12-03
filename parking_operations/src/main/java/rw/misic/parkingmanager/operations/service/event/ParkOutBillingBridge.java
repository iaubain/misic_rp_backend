package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.service.loader.ParkingIntegrationTemplatesSeeder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;

/**
 * On {@link ChargeCalculatedEvent} (fires after park-out + charge compute), posts the ticket
 * to {@code misic-record-parking-billing}. Idempotent at the upstream level — requestId
 * ({@code = ticketId = parkingChargeId}) is deduplicated to {@code code 101}.
 */
@Component
public class ParkOutBillingBridge {

    private static final Logger log = LoggerFactory.getLogger(ParkOutBillingBridge.class);

    private static final String DATE_FMT = "yyyy-MM-dd HH:mm:ss";

    private final ParkingLogReadRepository readRepo;
    private final IntegrationUtil integration;
    private final ParkingOperationsProperties props;

    public ParkOutBillingBridge(ParkingLogReadRepository readRepo,
                                IntegrationUtil integration,
                                ParkingOperationsProperties props) {
        this.readRepo = readRepo;
        this.integration = integration;
        this.props = props;
    }

    @EventListener
    public void on(ChargeCalculatedEvent event) {
        ParkingLog pl = readRepo.findById(event.parkingLogId()).orElse(null);
        if (pl == null || pl.getParkingChargeId() == null) {
            log.warn("ChargeCalculated[{}]: log or ticketId missing — billing skipped", event.parkingLogId());
            return;
        }
        if (pl.isBillingRecorded()) {
            log.debug("ChargeCalculated[{}]: billing already recorded — skip", pl.getId());
            return;
        }
        Map<String, Object> ctx = buildContext(pl);
        integration.invokeAsync(ParkingIntegrationTemplatesSeeder.TPL_RECORD_BILLING, ctx, pl.getId());
        log.info("ChargeCalculated[{}]: billing load submitted (ticketId={}, amount={})",
                pl.getId(), pl.getParkingChargeId(), pl.getParkingCharges());
    }

    /**
     * Shared by the retry scheduler. Builds the upstream payload once so retry + first-run
     * share the same shape.
     */
    public Map<String, Object> buildContext(ParkingLog pl) {
        String userId = pl.getParkOutSession() == null ? null : pl.getParkOutSession().getUserId();
        if (userId == null || userId.isBlank()) userId = pl.getUpdatedBy();
        if (userId == null || userId.isBlank()) userId = pl.getCreatedBy();

        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("requestId",       pl.getParkingChargeId());
        ctx.put("ticketId",        pl.getParkingChargeId());
        ctx.put("requestorUserId", nullSafe(userId));
        ctx.put("conductorId",     nullSafe(userId));
        ctx.put("plateNumber",     pl.getVehicleNumberPlate());
        ctx.put("brandName",       brandName(pl));
        ctx.put("ticketAmount",    pl.getParkingCharges() == null ? 0 : pl.getParkingCharges().intValue());
        ctx.put("parkingId",       props.getBilling().getParkingId());
        ctx.put("startTime",       fmt(pl.getParkInTime()));
        ctx.put("endTime",         fmt(pl.getParkOutTime()));
        return ctx;
    }

    private String brandName(ParkingLog pl) {
        if (pl.getVehicleType() != null && !pl.getVehicleType().isBlank()) return pl.getVehicleType();
        return props.getBilling().getFallbackBrandName();
    }

    private static String fmt(Date d) {
        if (d == null) return "";
        SimpleDateFormat f = new SimpleDateFormat(DATE_FMT);
        f.setTimeZone(TimeZone.getDefault());
        return f.format(d);
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }
}
