package rw.misic.parkingmanager.operations.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.common.InspectionStatus;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingInspectionCallReadRepository;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingInspectionCallWriteRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.operations.service.event.InspectionActionedEvent;
import rw.misic.parkingmanager.operations.service.event.InspectionReopenedEvent;
import rw.misic.parkingmanager.operations.service.event.ParkInInitiatedEvent;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class ParkingInspectionServiceImpl implements ParkingInspectionService {

    private static final Logger log = LoggerFactory.getLogger(ParkingInspectionServiceImpl.class);

    private final ParkingInspectionCallWriteRepository writeRepo;
    private final ParkingInspectionCallReadRepository readRepo;
    private final ParkingLogReadRepository parkingLogReadRepo;
    private final ParkingLogWriteRepository parkingLogWriteRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public ParkingInspectionServiceImpl(
            ParkingInspectionCallWriteRepository writeRepo,
            ParkingInspectionCallReadRepository readRepo,
            ParkingLogReadRepository parkingLogReadRepo,
            ParkingLogWriteRepository parkingLogWriteRepo,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.writeRepo = writeRepo;
        this.readRepo = readRepo;
        this.parkingLogReadRepo = parkingLogReadRepo;
        this.parkingLogWriteRepo = parkingLogWriteRepo;
        this.events = events;
        this.props = props;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingInspectionCall stillInParking(RequestBaseData ctx, String inspectionId) {
        ParkingInspectionCall insp = requireOngoing(inspectionId);
        insp.setInspectionStatus(InspectionStatus.USER_COMPLETED);
        insp.setInspectionMessage("user confirmed still in parking");
        insp.setUpdatedBy(currentUser(ctx));
        ParkingInspectionCall saved = writeRepo.save(insp);

        // If the underlying log was already auto-parked-out AND billed (i.e. charges published),
        // we cannot reopen the closed row — its parkingChargeId was sent upstream and must not be
        // mutated. Open a fresh ONGOING log for the same plate starting at the old parkOutTime so
        // the clock resumes from the moment the system decided the vehicle had left.
        ParkingLog successor = createSuccessorLogIfClosedAndBilled(saved.getParkingLogId());
        if (successor != null) {
            log.info("inspection[{}] STILL_IN_PARKING → spawned successor log {} for plate {} (parkIn={})",
                    saved.getId(), successor.getId(), successor.getVehicleNumberPlate(), successor.getParkInTime());
        }

        events.publishEvent(new InspectionActionedEvent(
                saved.getId(), saved.getParkingLogId(),
                InspectionActionedEvent.Action.STILL_IN_PARKING));
        log.info("inspection[{}] on log {} resolved: STILL_IN_PARKING", saved.getId(), saved.getParkingLogId());
        return saved;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingInspectionCall outOfParking(RequestBaseData ctx, String inspectionId) {
        ParkingInspectionCall insp = requireOngoing(inspectionId);
        insp.setInspectionStatus(InspectionStatus.USER_COMPLETED);
        insp.setInspectionMessage("user confirmed out of parking");
        insp.setUpdatedBy(currentUser(ctx));
        ParkingInspectionCall saved = writeRepo.save(insp);
        events.publishEvent(new InspectionActionedEvent(
                saved.getId(), saved.getParkingLogId(),
                InspectionActionedEvent.Action.OUT_OF_PARKING));
        log.info("inspection[{}] on log {} resolved: OUT_OF_PARKING", saved.getId(), saved.getParkingLogId());
        return saved;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingInspectionCall reopen(RequestBaseData ctx, String inspectionId) {
        ParkingInspectionCall insp = readRepo.findById(inspectionId)
                .orElseThrow(() -> ResourceNotFoundException.of("ParkingInspectionCall", inspectionId));

        if (insp.getInspectionStatus() == InspectionStatus.USER_COMPLETED) {
            // The conductor already chose — they'd have to raise a new inspection instead.
            throw ApplicationException.conflict("INSPECTION_ALREADY_RESOLVED_BY_USER",
                    "inspection " + inspectionId + " was already resolved by the user; cannot reopen");
        }

        if (insp.getInspectionStatus() == InspectionStatus.ONGOING) {
            // Idempotent — re-fire FCM only. No DB mutation.
            events.publishEvent(new InspectionReopenedEvent(insp.getId(), insp.getParkingLogId(), insp.getKind()));
            log.info("inspection[{}] reopen requested but row is already ONGOING — re-fired FCM", insp.getId());
            return insp;
        }

        // AUTO_COMPLETED → ONGOING. New inspection_due = now + intervalMinutes.
        insp.setInspectionStatus(InspectionStatus.ONGOING);
        insp.setInspectionMessage("inspection reopened");
        long intervalMs = Duration.ofMinutes(props.getInspection().getIntervalMinutes()).toMillis();
        insp.setInspectionDue(new Date(System.currentTimeMillis() + intervalMs));
        insp.setUpdatedBy(currentUser(ctx));
        ParkingInspectionCall saved = writeRepo.save(insp);
        events.publishEvent(new InspectionReopenedEvent(saved.getId(), saved.getParkingLogId(), saved.getKind()));
        log.info("inspection[{}] reopened AUTO_COMPLETED → ONGOING; FCM re-fired", saved.getId());
        return saved;
    }

    @Override
    public ParkingInspectionCall getById(RequestBaseData ctx, String id) {
        return readRepo.findById(id).orElseThrow(() ->
                ResourceNotFoundException.of("ParkingInspectionCall", id));
    }

    @Override
    public PageResponse<ParkingInspectionCall> filter(RequestBaseData ctx, FilterRequest filter) {
        return readRepo.filter(filter);
    }

    private ParkingInspectionCall requireOngoing(String id) {
        ParkingInspectionCall insp = readRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("ParkingInspectionCall", id));
        if (insp.getInspectionStatus() != InspectionStatus.ONGOING) {
            throw ApplicationException.conflict("INSPECTION_ALREADY_RESOLVED",
                    "inspection " + id + " is already " + insp.getInspectionStatus());
        }
        return insp;
    }

    /**
     * When the original log was already COMPLETED and billing was published upstream, "still in
     * parking" cannot reopen it — the parking_charge_id is already on the accounts side. Instead,
     * we open a successor ONGOING log for the same plate so the stay resumes from where the
     * timeout cut it off.
     *
     * <p>Returns the new log or {@code null} when no successor is needed (either the original
     * is still ONGOING, or it was closed but billing hadn't been recorded yet — in that case the
     * caller should reopen the same row via a different path, which this scenario doesn't cover).
     */
    private ParkingLog createSuccessorLogIfClosedAndBilled(String parkingLogId) {
        if (parkingLogId == null) return null;
        ParkingLog old = parkingLogReadRepo.findById(parkingLogId).orElse(null);
        if (old == null) return null;
        if (old.getStatus() != ParkingStatus.COMPLETED) return null;
        if (!old.isBillingRecorded()) return null;
        if (old.getParkOutTime() == null) return null;

        ParkingLog fresh = new ParkingLog();
        fresh.setVehicleNumberPlate(old.getVehicleNumberPlate());
        fresh.setVehicleType(old.getVehicleType());
        fresh.setVehicleTariffType(old.getVehicleTariffType());
        fresh.setParkInSession(old.getParkInSession());
        // ParkIn resumes at the moment the previous row was auto-parked-out.
        fresh.setParkInTime(old.getParkOutTime());
        fresh.setStatus(ParkingStatus.ONGOING);
        long intervalMs = Duration.ofMinutes(props.getInspection().getIntervalMinutes()).toMillis();
        fresh.setNextInspectionDue(new Date(old.getParkOutTime().getTime() + intervalMs));
        fresh.setCreatedBy(old.getCreatedBy());
        // Billing / existing-balance are a new stay — start fresh.
        fresh.setBillingRecorded(false);
        fresh.setBillingRetryCount(0);
        fresh.setExistingBalance(BigDecimal.ZERO);
        // Leave a crumb pointing at the auto-closed predecessor so ops can trace the lineage.
        fresh.setActions(appendAction(null, Map.of(
                "actionName",    "ReopeningParkingSession",
                "correlationId", old.getId(),
                "message",       "successor of auto-closed log; parkIn resumed at previous parkOut"
        )));
        ParkingLog saved = parkingLogWriteRepo.save(fresh);
        events.publishEvent(new ParkInInitiatedEvent(saved.getId(), saved.getVehicleType()));
        return saved;
    }

    /**
     * Append an entry to a ParkingLog.actions array, returning the (possibly new) array.
     * Entries are whatever shape the caller supplies, but convention is
     * {@code {actionName, correlationId, message}}.
     */
    private static JsonNode appendAction(JsonNode existing, Map<String, ?> entry) {
        ArrayNode arr = (existing != null && existing.isArray())
                ? (ArrayNode) existing.deepCopy()
                : JsonNodeFactory.instance.arrayNode();
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        Map<String, Object> ordered = new LinkedHashMap<>(entry);
        for (Map.Entry<String, Object> e : ordered.entrySet()) {
            node.set(e.getKey(), UtilSerializer.toJsonNode(e.getValue()));
        }
        arr.add(node);
        return arr;
    }

    private static String currentUser(RequestBaseData ctx) {
        if (ctx == null || ctx.authorization() == null || ctx.authorization().isBlank()) return "system";
        return "authenticated";
    }
}
