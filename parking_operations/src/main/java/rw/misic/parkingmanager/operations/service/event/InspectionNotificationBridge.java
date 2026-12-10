package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity_util.IdentityUtil;
import rw.misic.parkingmanager.notification_util.NotificationUtil;
import rw.misic.parkingmanager.operations.models.common.InspectionKind;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bridges the in-process {@link InspectionCreatedEvent} (fired by the inspection due / verification
 * flows) into a notification request. Resolves the park-in session's FCM token via the
 * identity-util and asks the notification pipeline to deliver the {@code INSPECTION_CALL}
 * template. Fire-and-forget; silently skips if the session has no FCM token yet.
 *
 * <p>Only reacts to {@code REGULAR} inspections — the VERIFICATION kind is an internal
 * duplicate-plate reconciliation and doesn't go to the user.
 */
@Component
public class InspectionNotificationBridge {

    private static final Logger log = LoggerFactory.getLogger(InspectionNotificationBridge.class);
    private static final String TEMPLATE = "INSPECTION_CALL";

    private final ParkingLogReadRepository parkingLogRepo;
    private final IdentityUtil identity;
    private final NotificationUtil notifications;

    public InspectionNotificationBridge(
            ParkingLogReadRepository parkingLogRepo,
            IdentityUtil identity,
            NotificationUtil notifications
    ) {
        this.parkingLogRepo = parkingLogRepo;
        this.identity = identity;
        this.notifications = notifications;
    }

    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            readOnly = true,
            transactionManager = "parkingManagerReadTransactionManager")
    public void on(InspectionCreatedEvent event) {
        dispatch(event.inspectionId(), event.parkingLogId(), event.kind(), "created");
    }

    /** Reopen = AUTO_COMPLETED → ONGOING. Fire the same FCM so the conductor sees a fresh
     *  inspection prompt even though the row is reused. */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            readOnly = true,
            transactionManager = "parkingManagerReadTransactionManager")
    public void on(InspectionReopenedEvent event) {
        dispatch(event.inspectionId(), event.parkingLogId(), event.kind(), "reopened");
    }

    private void dispatch(String inspectionId, String parkingLogId, InspectionKind kind, String trigger) {
        if (kind != InspectionKind.REGULAR) return;

        ParkingLog pl = parkingLogRepo.findById(parkingLogId).orElse(null);
        if (pl == null || pl.getParkInSession() == null) {
            log.debug("inspection {} → no parking log or park-in session; skipping notification",
                    inspectionId);
            return;
        }

        String sessionId = pl.getParkInSession().getId();
        String fcmToken = identity.findFirebaseToken(sessionId).orElse(null);
        if (fcmToken == null) {
            log.debug("session {} has no firebase token; skipping inspection notification for log {}",
                    sessionId, pl.getId());
            return;
        }

        Map<String, String> values = new LinkedHashMap<>();
        values.put("eventId",      inspectionId);
        values.put("parkingLogId", pl.getId());
        values.put("plate",        pl.getVehicleNumberPlate());

        notifications.sendTemplated(TEMPLATE, fcmToken, pl.getParkInSession().getUserId(), values);
        log.info("dispatched {} notification for inspection {} ({}, plate={})",
                TEMPLATE, inspectionId, trigger, pl.getVehicleNumberPlate());
    }
}
