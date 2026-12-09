package rw.misic.parkingmanager.identity.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.config.AuthProperties;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.repository.read.parking_manager.UserSessionReadRepository;
import rw.misic.parkingmanager.identity_util.event.SessionLocationProbeBatch;
import rw.misic.parkingmanager.identity_util.event.SessionProbeTarget;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Fires a probe event for every currently-active session, in pages. The location module
 * listens, decides per device whether the last recorded fix is stale enough to warrant
 * an FCM {@code LOCATION_PROBE}, and fans out pushes.
 *
 * <p>Pagination lives here (one event per page) so a 10k-session deployment doesn't shove
 * a 10MB envelope through Spring's event bus. ShedLock guarantees only one node runs the
 * sweep even in a multi-instance deployment.
 */
@Component
public class LocationProbeScheduler {

    private static final Logger log = LoggerFactory.getLogger(LocationProbeScheduler.class);
    private static final String SOURCE = "identity";

    private final UserSessionReadRepository     readRepo;
    private final ApplicationEventPublisher     events;
    private final AuthProperties                props;

    public LocationProbeScheduler(UserSessionReadRepository readRepo,
                                  ApplicationEventPublisher events,
                                  AuthProperties props) {
        this.readRepo = readRepo;
        this.events = events;
        this.props = props;
    }

    @Scheduled(cron = "${identity.auth.location-probe.cron:0 0 */2 * * *}")
    @SchedulerLock(name = "LocationProbeScheduler.run",
            lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public void run() {
        AuthProperties.LocationProbe cfg = props.getLocationProbe();
        int pageSize = Math.max(1, cfg.getPageSize());

        long total = readRepo.countActive();
        if (total == 0) {
            log.debug("location probe: no active sessions, skipping sweep");
            return;
        }
        int totalPages = (int) ((total + pageSize - 1) / pageSize);

        int page = 0;
        long dispatched = 0;
        while (page < totalPages) {
            List<UserSession> sessions = readRepo.findActivePaged(PageRequest.of(page, pageSize));
            if (sessions.isEmpty()) break;

            List<SessionProbeTarget> targets = new ArrayList<>(sessions.size());
            for (UserSession s : sessions) {
                targets.add(new SessionProbeTarget(
                        s.getId(),
                        s.getUserId(),
                        deviceSerial(s.getDevice()),
                        s.getFirebaseToken(),
                        s.getLocationUpdateTimestamp()
                ));
            }
            SessionLocationProbeBatch batch = new SessionLocationProbeBatch(page, pageSize, totalPages, targets);
            events.publishEvent(DomainEvent.of(
                    SessionLocationProbeBatch.EVENT_TYPE,
                    SOURCE,
                    "page:" + page,
                    batch
            ));
            dispatched += targets.size();
            page++;
        }
        log.info("location probe: dispatched {} active session(s) across {} page(s)", dispatched, totalPages);
    }

    /** Extract {@code device.id} from the stored session device JSON — our deviceSerialNumber. */
    private static String deviceSerial(JsonNode device) {
        if (device == null || device.isNull()) return null;
        JsonNode id = device.get("id");
        if (id == null || id.isNull()) return null;
        return UtilSerializer.toJsonString(id).replaceAll("^\"|\"$", "");
    }
}
