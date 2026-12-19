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
import rw.misic.parkingmanager.operations.models.common.ParkingLogDto;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingDefaults;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.models.database.parking_manager.PlatePattern;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingDefaultsReadRepository;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.PlatePatternReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.operations.service.event.ChargeCalculatedEvent;
import rw.misic.parkingmanager.operations.service.event.DuplicateActiveParkDetectedEvent;
import rw.misic.parkingmanager.operations.service.event.ParkInInitiatedEvent;
import rw.misic.parkingmanager.operations.service.event.ParkOutInitiatedEvent;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.TariffReadRepository;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.VehicleTypeReadRepository;
import rw.misic.parkingmanager.utilities.UtilPlateSanitizer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.time.Duration;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@Service
public class ParkingLogServiceImpl implements ParkingLogService {

    private static final Logger log = LoggerFactory.getLogger(ParkingLogServiceImpl.class);

    private static final int CONDUCTOR_ROLE_ID = 4;
    private static final String BYPASS_COUNTRY_CODE = "OTHER";

    private final ParkingLogWriteRepository writeRepo;
    private final ParkingLogReadRepository readRepo;
    private final UserSessionReadRepository sessionReadRepo;
    private final UserSessionLookupService sessionLookup;
    private final PlatePatternReadRepository patternRepo;
    private final ParkingDefaultsReadRepository defaultsRepo;
    private final VehicleTypeReadRepository vehicleTypeRepo;
    private final TariffReadRepository tariffRepo;
    private final ChargeCalculator chargeCalculator;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public ParkingLogServiceImpl(
            ParkingLogWriteRepository writeRepo,
            ParkingLogReadRepository readRepo,
            UserSessionReadRepository sessionReadRepo,
            UserSessionLookupService sessionLookup,
            PlatePatternReadRepository patternRepo,
            ParkingDefaultsReadRepository defaultsRepo,
            VehicleTypeReadRepository vehicleTypeRepo,
            TariffReadRepository tariffRepo,
            ChargeCalculator chargeCalculator,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.writeRepo = writeRepo;
        this.readRepo = readRepo;
        this.sessionReadRepo = sessionReadRepo;
        this.sessionLookup = sessionLookup;
        this.patternRepo = patternRepo;
        this.defaultsRepo = defaultsRepo;
        this.vehicleTypeRepo = vehicleTypeRepo;
        this.tariffRepo = tariffRepo;
        this.chargeCalculator = chargeCalculator;
        this.events = events;
        this.props = props;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingLogDto parkIn(RequestBaseData ctx, ParkInRequest request, String sessionId) {
        UserSession session = requireSession(sessionId);

        String plate = UtilPlateSanitizer.sanitize(request.vehicleNumberPlate());
        if (plate == null) {
            throw ApplicationException.badRequest("PLATE_INVALID",
                    "vehicleNumberPlate must contain at least one alphanumeric character");
        }
        validatePlateAgainstCountry(plate, request.countryCode());

        // Same-user duplicate guard — reject a double-tap from the same conductor on the same
        // plate. Checked BEFORE the cross-user plate-collision query so we don't accidentally
        // trigger a VERIFICATION_REQUIRED row + inspection against the user's own ONGOING log.
        Optional<ParkingLog> sameUserOngoing = readRepo
                .findFirstByVehicleNumberPlateAndCreatedByAndStatusOrderByParkInTimeDesc(
                        plate, session.getUserId(), ParkingStatus.ONGOING);
        if (sameUserOngoing.isPresent()) {
            throw ApplicationException.conflict("PARKING_LOG_ALREADY_ACTIVE",
                    "you already have an ongoing parking log " + sameUserOngoing.get().getId() +
                            " for plate " + plate);
        }

        Optional<ParkingLog> existing = readRepo
                .findFirstByVehicleNumberPlateAndStatusOrderByParkInTimeDesc(plate, ParkingStatus.ONGOING);

        String vehicleType = resolveVehicleType(request.vehicleType());
        Tariff tariff = resolveTariffFor(vehicleType);

        Date now = new Date();
        ParkingLog entity = new ParkingLog();
        entity.setVehicleNumberPlate(plate);
        entity.setVehicleType(vehicleType);
        entity.setVehicleTariffType(tariff);
        entity.setParkInSession(session);
        entity.setParkInTime(now);
        // stamp the ACTUAL userId so park-out authz (role 4 → own vehicles only) works
        entity.setCreatedBy(session.getUserId());
        // Snapshot the park-in zone from session.deployment.zone.id so cross-zone reports
        // stay stable even if the conductor is re-deployed mid-stay.
        entity.setParkInLocationId(zoneIdFromSession(session));

        if (existing.isPresent()) {
            entity.setStatus(ParkingStatus.VERIFICATION_REQUIRED);
            ParkingLog saved = writeRepo.save(entity);
            events.publishEvent(new DuplicateActiveParkDetectedEvent(
                    existing.get().getId(), saved.getId(), plate));
            log.info("park-in[{}]: plate {} has active log {}, created VERIFICATION_REQUIRED {}",
                    saved.getId(), plate, existing.get().getId(), saved.getId());
            return ParkingLogDto.from(saved);
        }

        entity.setStatus(ParkingStatus.ONGOING);
        entity.setNextInspectionDue(plus(now, Duration.ofMinutes(props.getInspection().getIntervalMinutes())));
        ParkingLog saved = writeRepo.save(entity);
        events.publishEvent(new ParkInInitiatedEvent(saved.getId(), vehicleType));
        log.info("park-in[{}]: plate {} ongoing, next inspection at {}",
                saved.getId(), plate, saved.getNextInspectionDue());
        return ParkingLogDto.from(saved);
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingLogDto parkOut(RequestBaseData ctx, String parkingLogId, String sessionId) {
        UserSession session = requireSession(sessionId);
        // Load via writeRepo so the entity is attached to the current write TX — the sync
        // charge calculation below needs to initialize the lazy Tariff proxy.
        ParkingLog pl = writeRepo.findById(parkingLogId).orElseThrow(() ->
                rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException.of("ParkingLog", parkingLogId));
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
        // Zone where the vehicle was closed out — may differ from parkInLocationId when a
        // different conductor at a different zone performs the park-out.
        pl.setParkOutLocationId(zoneIdFromSession(session));

        // Compute charges inline so the response already carries parkUnitSpent / parkingCharges /
        // parkingChargeId. The ChargeCalculationListener remains as a safety net for the recon
        // + inspection-resolution code paths that re-fire ParkOutInitiatedEvent without re-entering
        // this method — it short-circuits when parkingChargeId is already set.
        chargeCalculator.applyIfMissing(pl);

        ParkingLog saved = writeRepo.save(pl);
        // ParkOutInitiatedEvent kept for the recon safety net + any future listeners.
        events.publishEvent(new ParkOutInitiatedEvent(saved.getId()));
        // ChargeCalculatedEvent fires AFTER_COMMIT (billing bridge, owner SMS, contact refresh).
        if (saved.getParkingCharges() != null) {
            events.publishEvent(new ChargeCalculatedEvent(saved.getId(),
                    saved.getParkUnitSpent() == null ? 0 : saved.getParkUnitSpent(),
                    saved.getParkingCharges()));
        }
        log.info("park-out[{}]: plate {} parked out at {}, charges={}",
                saved.getId(), saved.getVehicleNumberPlate(), saved.getParkOutTime(), saved.getParkingCharges());
        return ParkingLogDto.from(saved);
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ParkingLogDto getById(RequestBaseData ctx, String id) {
        ParkingLog pl = requireById(id);
        touchLazy(pl);
        return ParkingLogDto.from(pl);
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PageResponse<ParkingLogDto> filter(RequestBaseData ctx, FilterRequest filter) {
        PageResponse<ParkingLog> page = readRepo.filter(filter);
        page.getContent().forEach(this::touchLazy);
        return page.map(ParkingLogDto::from);
    }

    /**
     * Fill in the vehicle type when the request omits it, using the configured fallback
     * on the {@code parking_defaults} singleton row (default: {@code class_1}). The
     * provenance field is read for future BACKEND_PROVIDED wiring — today both branches
     * resolve the same way.
     */
    private String resolveVehicleType(String fromRequest) {
        if (fromRequest != null && !fromRequest.isBlank()) return fromRequest;
        ParkingDefaults defaults = defaultsRepo.findByName(ParkingDefaults.SINGLETON_NAME).orElse(null);
        if (defaults == null) return "class_1";
        String fallback = defaults.getDefaultVehicleTypeName();
        return (fallback == null || fallback.isBlank()) ? "class_1" : fallback;
    }

    /**
     * Look up the tariff row for a given vehicle type name, falling back to the default
     * vehicle type's tariff when the requested one has none configured. Returns {@code null}
     * only when even the fallback has no tariff — park-in stays allowed in that case and
     * charges just resolve to zero (operator misconfig, not a mobile-blocker).
     */
    private Tariff resolveTariffFor(String vehicleTypeName) {
        Tariff direct = findFirstTariffForTypeName(vehicleTypeName);
        if (direct != null) return direct;

        String fallbackName = resolveVehicleType(null); // defaults singleton → "class_1"
        if (fallbackName.equals(vehicleTypeName)) {
            log.warn("no tariff configured for default vehicle type '{}'; charges will be 0", vehicleTypeName);
            return null;
        }
        Tariff fallback = findFirstTariffForTypeName(fallbackName);
        if (fallback == null) {
            log.warn("no tariff for '{}' and no fallback on default '{}'; charges will be 0",
                    vehicleTypeName, fallbackName);
        } else {
            log.info("park-in: tariff missing for '{}', falling back to default '{}' tariff {}",
                    vehicleTypeName, fallbackName, fallback.getId());
        }
        return fallback;
    }

    private Tariff findFirstTariffForTypeName(String name) {
        if (name == null || name.isBlank()) return null;
        VehicleType vt = vehicleTypeRepo.findByName(name).orElse(null);
        if (vt == null) return null;
        return tariffRepo.findAllByVehicleType_Id(vt.getId()).stream().findFirst().orElse(null);
    }

    /**
     * Validate a sanitized plate against the PlatePattern catalog for its country.
     * <ul>
     *   <li>Null / blank country → skip (operator discretion).</li>
     *   <li>{@value #BYPASS_COUNTRY_CODE} sentinel → skip (matches mobile 'Others' behaviour).</li>
     *   <li>Unknown country → 400 PLATE_COUNTRY_UNKNOWN (fail closed; forces ops to seed the catalog).</li>
     *   <li>Empty patterns array → skip (catalog entry marks the country as pass-through).</li>
     *   <li>At least one pattern matches → ok.</li>
     *   <li>No pattern matches → 400 PLATE_PATTERN_MISMATCH.</li>
     * </ul>
     * Patterns are OR-joined into a single alternation for a single regex compile per call;
     * callers downstream never re-run this check.
     */
    private void validatePlateAgainstCountry(String sanitizedPlate, String countryCode) {
        if (countryCode == null || countryCode.isBlank()) return;
        String code = countryCode.trim().toUpperCase(Locale.ROOT);
        if (BYPASS_COUNTRY_CODE.equals(code)) return;

        PlatePattern catalog = patternRepo.findByCountryCode(code)
                .orElseThrow(() -> ApplicationException.badRequest("PLATE_COUNTRY_UNKNOWN",
                        "no plate-pattern catalog entry for country " + code));

        if (catalog.getPatterns() == null || !catalog.getPatterns().isArray() || catalog.getPatterns().isEmpty()) {
            return; // pass-through country (empty catalog) — mirrors mobile semantics
        }

        StringBuilder alt = new StringBuilder();
        for (int i = 0; i < catalog.getPatterns().size(); i++) {
            String p = catalog.getPatterns().get(i).asString();
            if (p == null || p.isBlank()) continue;
            if (!alt.isEmpty()) alt.append('|');
            alt.append("(?:").append(p).append(')');
        }
        if (alt.isEmpty()) return;

        Pattern compiled;
        try {
            compiled = Pattern.compile(alt.toString());
        } catch (PatternSyntaxException ex) {
            log.warn("plate-pattern catalog for {} contains invalid regex, skipping validation: {}", code, ex.getMessage());
            return;
        }
        if (!compiled.matcher(sanitizedPlate).matches()) {
            throw ApplicationException.badRequest("PLATE_PATTERN_MISMATCH",
                    "plate '" + sanitizedPlate + "' does not match any " + code + " pattern");
        }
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

    /**
     * Pull {@code deployment.zone.id} out of the session's JSON blob. Returns {@code null} if
     * the session has no deployment attached or the id field is missing / non-numeric — the
     * column is nullable, so a missing zone id just leaves the log's location stamp blank.
     */
    private static Integer zoneIdFromSession(UserSession session) {
        if (session == null || session.getDeployment() == null) return null;
        var deployment = session.getDeployment();
        if (!deployment.has("zone")) return null;
        var zone = deployment.get("zone");
        if (zone == null || zone.isNull() || !zone.has("id")) return null;
        var idNode = zone.get("id");
        if (idNode == null || idNode.isNull()) return null;
        if (idNode.isIntegralNumber()) return idNode.asInt();
        try {
            return Integer.parseInt(idNode.asString().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
