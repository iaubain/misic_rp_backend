package rw.misic.parkingmanager.location.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity_util.IdentityUtil;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.identity_util.event.UserLocationRecordedEvent;
import rw.misic.parkingmanager.location.config.LocationProperties;
import rw.misic.parkingmanager.location.models.common.CreateUserLocationRequest;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.location.repository.read.parking_manager.UserLocationReadRepository;
import rw.misic.parkingmanager.location.repository.write.parking_manager.UserLocationWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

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
    public UserLocation create(String sessionId, String deviceSerialNumber, CreateUserLocationRequest request) {
        SessionLite session = requireSession(sessionId);
        if (deviceSerialNumber == null || deviceSerialNumber.isBlank()) {
            throw ApplicationException.badRequest("DEVICE_ID_REQUIRED",
                    "X-Device-Id header is required to record a location");
        }
        UserLocation row = new UserLocation();
        row.setDeviceSerialNumber(deviceSerialNumber);
        row.setSessionId(session.sessionId());
        row.setDevice(request.device()   == null ? null : UtilSerializer.toJsonNode(request.device()));
        row.setLocation(UtilSerializer.toJsonNode(request.location()));
        row.setCreatedBy(session.userId());
        UserLocation saved = writeRepo.save(row);
        // Lowest-priority metadata hook for identity — stamp location_update_timestamp on
        // the session so the next probe cycle can skip this device.
        events.publishEvent(DomainEvent.of(
                UserLocationRecordedEvent.EVENT_TYPE,
                "location",
                saved.getId(),
                new UserLocationRecordedEvent(session.sessionId(), deviceSerialNumber, saved.getCreatedDate())
        ));
        return saved;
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
}
