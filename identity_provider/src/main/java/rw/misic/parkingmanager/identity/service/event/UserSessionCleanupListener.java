package rw.misic.parkingmanager.identity.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.repository.read.parking_manager.UserSessionReadRepository;
import rw.misic.parkingmanager.identity.repository.write.parking_manager.UserSessionWriteRepository;

import java.util.Date;
import java.util.List;

@Component
public class UserSessionCleanupListener {

    private static final Logger log = LoggerFactory.getLogger(UserSessionCleanupListener.class);

    private final UserSessionReadRepository readRepo;
    private final UserSessionWriteRepository writeRepo;

    public UserSessionCleanupListener(
            UserSessionReadRepository readRepo,
            UserSessionWriteRepository writeRepo
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
    }

    /**
     * End every other active session the user holds. Runs on the async multicaster
     * (virtual-thread executor from AsynchronousSpringEventsConfig) — the request
     * thread returns the new session immediately; older ones are ended out of band.
     */
    @EventListener
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void onAuthenticated(SuccessfulAuthenticationEvent event) {
        List<UserSession> toEnd = readRepo.findAllByUserIdAndActiveTrueAndSessionStartsLessThan(
                event.userId(), event.currentSessionStarts());
        if (toEnd.isEmpty()) return;

        Date now = new Date();
        toEnd.forEach(s -> {
            s.setActive(false);
            s.setSessionEnds(now);
        });
        writeRepo.saveAll(toEnd);
        log.info("ended {} stale session(s) for userId={} after new session {}",
                toEnd.size(), event.userId(), event.currentSessionId());
    }
}
