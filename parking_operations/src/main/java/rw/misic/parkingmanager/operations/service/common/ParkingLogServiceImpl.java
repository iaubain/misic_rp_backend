package rw.misic.parkingmanager.operations.service.common;

import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.models.common.SessionPrincipal;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.repository.read.parking_manager.UserSessionReadRepository;
import rw.misic.parkingmanager.identity.service.common.UserSessionLookupService;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.common.ParkInRequest;
import rw.misic.parkingmanager.operations.models.common.ParkOutRequest;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.operations.service.event.DuplicateActiveParkDetectedEvent;
import rw.misic.parkingmanager.operations.service.event.ParkInInitiatedEvent;
import rw.misic.parkingmanager.operations.service.event.ParkOutInitiatedEvent;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.time.Duration;
import java.util.Date;
import java.util.Optional;

@Service
public class ParkingLogServiceImpl implements ParkingLogService {

    private static final Logger log = LoggerFactory.getLogger(ParkingLogServiceImpl.class);

    private static final int CONDUCTOR_ROLE_ID = 4;

    private final ParkingLogWriteRepository writeRepo;
    private final ParkingLogReadRepository readRepo;
    private final UserSessionReadRepository sessionReadRepo;
    private final UserSessionLookupService sessionLookup;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public ParkingLogServiceImpl(
            ParkingLogWriteRepository writeRepo,
            ParkingLogReadRepository readRepo,
            UserSessionReadRepository sessionReadRepo,
            UserSessionLookupService sessionLookup,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.writeRepo = writeRepo;
        this.readRepo = readRepo;
        this.sessionReadRepo = sessionReadRepo;
        this.sessionLookup = sessionLookup;
        this.events = events;
        this.props = props;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingLog parkIn(RequestBaseData ctx, ParkInRequest request) {
        UserSession session = requireSession(request.parkInSessionId());

        Optional<ParkingLog> existing = readRepo
                .findFirstByVehicleNumberPlateAndStatusOrderByParkInTimeDesc(
                        request.vehicleNumberPlate(), ParkingStatus.ONGOING);

        Date now = new Date();
        ParkingLog entity = new ParkingLog();
        entity.setVehicleNumberPlate(request.vehicleNumberPlate());
        entity.setVehicleType(request.vehicleType());
        entity.setParkInSession(session);
        entity.setParkInTime(now);
        // stamp the ACTUAL userId so park-out authz (role 4 → own vehicles only) works
        entity.setCreatedBy(session.getUserId());

        if (existing.isPresent()) {
            entity.setStatus(ParkingStatus.VERIFICATION_REQUIRED);
            ParkingLog saved = writeRepo.save(entity);
            events.publishEvent(new DuplicateActiveParkDetectedEvent(
                    existing.get().getId(), saved.getId(), request.vehicleNumberPlate()));
            log.info("park-in[{}]: plate {} has active log {}, created VERIFICATION_REQUIRED {}",
                    saved.getId(), request.vehicleNumberPlate(), existing.get().getId(), saved.getId());
            return saved;
        }

        entity.setStatus(ParkingStatus.ONGOING);
        entity.setNextInspectionDue(plus(now, Duration.ofMinutes(props.getInspection().getIntervalMinutes())));
        ParkingLog saved = writeRepo.save(entity);
        events.publishEvent(new ParkInInitiatedEvent(saved.getId(), request.vehicleType()));
        log.info("park-in[{}]: plate {} ongoing, next inspection at {}",
                saved.getId(), request.vehicleNumberPlate(), saved.getNextInspectionDue());
        return saved;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingLog parkOut(RequestBaseData ctx, ParkOutRequest request) {
        UserSession session = requireSession(request.parkOutSessionId());
        ParkingLog pl = requireById(request.parkingLogId());
        if (pl.getStatus() == ParkingStatus.COMPLETED) {
            throw ApplicationException.conflict("PARKING_LOG_ALREADY_COMPLETED",
                    "parking log " + pl.getId() + " is already completed");
        }

        // Role-based authorisation: conductors (role 4) may only park-out logs they parked in.
        SessionPrincipal principal = sessionLookup.findPrincipal(session.getId());
        if (principal != null && principal.roleId() != null
                && principal.roleId() == CONDUCTOR_ROLE_ID
                && !session.getUserId().equals(pl.getCreatedBy())) {
            throw new ApplicationException(403, "PARK_OUT_NOT_OWNER",
                    "conductors may only park-out vehicles they parked in");
        }

        pl.setParkOutSession(session);
        pl.setParkOutTime(new Date());
        pl.setStatus(ParkingStatus.COMPLETED);
        pl.setUpdatedBy(session.getUserId());
        ParkingLog saved = writeRepo.save(pl);
        events.publishEvent(new ParkOutInitiatedEvent(saved.getId()));
        log.info("park-out[{}]: plate {} parked out at {}",
                saved.getId(), saved.getVehicleNumberPlate(), saved.getParkOutTime());
        return saved;
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ParkingLog getById(RequestBaseData ctx, String id) {
        ParkingLog pl = requireById(id);
        touchLazy(pl);
        return pl;
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PageResponse<ParkingLog> filter(RequestBaseData ctx, FilterRequest filter) {
        PageResponse<ParkingLog> page = readRepo.filter(filter);
        page.getContent().forEach(this::touchLazy);
        return page;
    }

    /** Materialize lazy relations (including Tariff → VehicleType) before the TX closes. */
    private void touchLazy(ParkingLog pl) {
        if (pl.getVehicleTariffType() != null) {
            Hibernate.initialize(pl.getVehicleTariffType());
            Hibernate.initialize(pl.getVehicleTariffType().getVehicleType());
        }
        Hibernate.initialize(pl.getParkInSession());
        Hibernate.initialize(pl.getParkOutSession());
    }

    // --- helpers ---

    private ParkingLog requireById(String id) {
        return readRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("ParkingLog", id));
    }

    private UserSession requireSession(String sessionId) {
        return sessionReadRepo.findById(sessionId)
                .orElseThrow(() -> ApplicationException.badRequest("SESSION_NOT_FOUND",
                        "conductor session not found: " + sessionId));
    }

    private static Date plus(Date base, Duration d) {
        return new Date(base.getTime() + d.toMillis());
    }

    private static String currentUser(RequestBaseData ctx) {
        if (ctx == null || ctx.authorization() == null || ctx.authorization().isBlank()) return "system";
        return "authenticated";
    }
}
