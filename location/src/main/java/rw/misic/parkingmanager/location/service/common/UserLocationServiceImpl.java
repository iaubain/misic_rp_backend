package rw.misic.parkingmanager.location.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.models.common.DeviceInfo;
import rw.misic.parkingmanager.identity_util.IdentityUtil;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.identity_util.event.UserLocationRecordedEvent;
import rw.misic.parkingmanager.location.config.LocationProperties;
import rw.misic.parkingmanager.location.models.common.BatchUserLocationRequest;
import rw.misic.parkingmanager.location.models.common.CreateUserLocationRequest;
import rw.misic.parkingmanager.location.models.common.LocationCadence;
import rw.misic.parkingmanager.location.models.common.LocationCreateResponse;
import rw.misic.parkingmanager.location.models.common.LocationFix;
import rw.misic.parkingmanager.location.models.common.LocationProfile;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.location.repository.read.parking_manager.UserLocationReadRepository;
import rw.misic.parkingmanager.location.repository.write.parking_manager.UserLocationWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
public class UserLocationServiceImpl implements UserLocationService {

    private static final Logger log = LoggerFactory.getLogger(UserLocationServiceImpl.class);

    private final UserLocationWriteRepository writeRepo;
    private final UserLocationReadRepository  readRepo;
    private final IdentityUtil                identity;
    private final LocationProperties          props;
    private final ApplicationEventPublisher   events;

    public UserLocationServiceImpl(UserLocationWriteRepository writeRepo,
                                   UserLocationReadRepository readRepo,
                                   IdentityUtil identity,
                                   LocationProperties props,
                                   ApplicationEventPublisher events) {
        this.writeRepo = writeRepo;
        this.readRepo = readRepo;
        this.identity = identity;
        this.props = props;
        this.events = events;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public LocationCreateResponse create(String sessionId, String deviceSerialNumber,
                                         CreateUserLocationRequest request) {
        SessionLite session = requireSession(sessionId);
        requireDeviceSerial(deviceSerialNumber);

        UserLocation saved = persistFix(session, deviceSerialNumber, request.device(), request.location());
        emitRecorded(session.sessionId(), deviceSerialNumber, saved);

        return new LocationCreateResponse(1, saved, cadenceFor(session.sessionId()));
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public LocationCreateResponse createBatch(String sessionId, String deviceSerialNumber,
                                              BatchUserLocationRequest request) {
        SessionLite session = requireSession(sessionId);
        requireDeviceSerial(deviceSerialNumber);
        int max = Math.max(1, props.getBatch().getMaxFixes());
        if (request.fixes().size() > max) {
            throw ApplicationException.badRequest("LOCATION_BATCH_TOO_LARGE",
                    "fixes exceeds the maximum of " + max + " per call");
        }

        UserLocation latest = null;
        for (LocationFix fix : request.fixes()) {
            UserLocation saved = persistFix(session, deviceSerialNumber, request.device(), fix);
            latest = saved;
        }
        // Emit ONE recorded event per batch, carrying the latest fix — the identity-side listener
        // just writes a metadata column, so N events for a batch would be wasteful.
        if (latest != null) {
            emitRecorded(session.sessionId(), deviceSerialNumber, latest);
        }

        return new LocationCreateResponse(request.fixes().size(), latest, cadenceFor(session.sessionId()));
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PageResponse<UserLocation> filter(String sessionId, FilterRequest filter) {
        SessionLite session = requireSession(sessionId);
        List<Integer> forbidden = props.getFilter().getForbiddenRoleIds();
        if (session.roleId() != null && forbidden != null && forbidden.contains(session.roleId())) {
            throw new ApplicationException(403, "LOCATION_FILTER_FORBIDDEN",
                    "role " + session.roleId() + " is not permitted to query locations");
        }
        return readRepo.filter(filter == null ? new FilterRequest() : filter);
    }

    /* ---------------- helpers ---------------- */

    private UserLocation persistFix(SessionLite session, String deviceSerialNumber,
                                    DeviceInfo device, LocationFix fix) {
        UserLocation row = new UserLocation();
        row.setDeviceSerialNumber(deviceSerialNumber);
        row.setSessionId(session.sessionId());
        row.setDevice(device == null ? null : UtilSerializer.toJsonNode(device));
        row.setLocation(UtilSerializer.toJsonNode(fix));
        row.setCapturedAt(fix.capturedAt());
        row.setCreatedBy(session.userId());
        return writeRepo.save(row);
    }

    private void emitRecorded(String sessionId, String deviceSerialNumber, UserLocation saved) {
        events.publishEvent(DomainEvent.of(
                UserLocationRecordedEvent.EVENT_TYPE,
                "location",
                sessionId,
                new UserLocationRecordedEvent(
                        sessionId,
                        deviceSerialNumber,
                        saved.getCreatedDate(),
                        saved.getLocation()
                )
        ));
    }

    /**
     * Resolve the cadence to echo back. Priority:
     *   1. Session's {@code location_profile} column (operator override), if set.
     *   2. Configured default ({@code location.cadence.profile-default}).
     */
    private LocationCadence cadenceFor(String sessionId) {
        LocationProfile profile = identity.findLocationProfile(sessionId)
                .map(UserLocationServiceImpl::parseProfile)
                .orElse(props.getCadence().getProfileDefault());

        LocationProperties.Cadence cfg = props.getCadence();
        return switch (profile) {
            case DISPATCH_ACTIVE  -> build(profile, cfg.getDispatchActive());
            case SUSPENDED        -> new LocationCadence(profile, null, 0, null);
            case SHIFT_BACKGROUND -> build(profile, cfg.getShiftBackground());
        };
    }

    private static LocationCadence build(LocationProfile profile, LocationProperties.Cadence.Profile p) {
        Date next = new Date(System.currentTimeMillis() + Math.max(1, p.getSeconds()) * 1000L);
        return new LocationCadence(profile, next, p.getMinMoveMeters(), p.getMaxSilenceMinutes());
    }

    private static LocationProfile parseProfile(String raw) {
        try {
            return LocationProfile.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            log.warn("unknown location_profile value '{}' on session; falling back to default", raw);
            return null;
        }
    }

    private SessionLite requireSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw ApplicationException.unauthorized("LOCATION_SESSION_REQUIRED",
                    "authenticated session required");
        }
        SessionLite s = identity.findSession(sessionId)
                .orElseThrow(() -> ApplicationException.unauthorized("LOCATION_SESSION_INVALID",
                        "session " + sessionId + " not found"));
        if (!s.active()) {
            throw ApplicationException.unauthorized("LOCATION_SESSION_INACTIVE",
                    "session " + sessionId + " is inactive");
        }
        return s;
    }

    private static void requireDeviceSerial(String deviceSerialNumber) {
        if (deviceSerialNumber == null || deviceSerialNumber.isBlank()) {
            throw ApplicationException.badRequest("DEVICE_ID_REQUIRED",
                    "X-Device-Id header is required to record a location");
        }
    }
}
