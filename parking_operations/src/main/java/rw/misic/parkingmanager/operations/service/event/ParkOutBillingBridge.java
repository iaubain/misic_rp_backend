package rw.misic.parkingmanager.operations.service.event;

import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.service.loader.ParkingIntegrationTemplatesSeeder;
import tools.jackson.databind.JsonNode;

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

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerReadTransactionManager")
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
        UserSession poutSession = pl.getParkOutSession();
        if (poutSession != null) Hibernate.initialize(poutSession); // materialise lazy proxy
        String userId = poutSession == null ? null : poutSession.getUserId();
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
        ctx.put("parkingId",       resolveParkingId(pl));
        ctx.put("startTime",       fmt(pl.getParkInTime()));
        ctx.put("endTime",         fmt(pl.getParkOutTime()));
        return ctx;
    }

    private String brandName(ParkingLog pl) {
        if (pl.getVehicleType() != null && !pl.getVehicleType().isBlank()) return pl.getVehicleType();
        return props.getBilling().getFallbackBrandName();
    }

    /**
     * Prefer the park-out session's {@code deployment.zone.id} (= agentZoneId stamped at
     * login). Fall back to the park-in session, then to the configured default when
     * neither carries one (legacy sessions created before deployment was persisted).
     */
    private String resolveParkingId(ParkingLog pl) {
        String fromOut = readZoneId(pl.getParkOutSession());
        if (fromOut != null) return fromOut;
        String fromIn = readZoneId(pl.getParkInSession());
        if (fromIn != null) return fromIn;
        return props.getBilling().getParkingId();
    }

    private static String readZoneId(UserSession session) {
        if (session == null || session.getDeployment() == null) return null;
        JsonNode zone = session.getDeployment().path("zone");
        if (zone.isMissingNode() || zone.isNull()) return null;
        JsonNode id = zone.path("id");
        if (id.isMissingNode() || id.isNull()) return null;
        String s = id.isTextual() ? id.asString() : id.toString();
        return s.isBlank() ? null : s;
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
