package rw.misic.parkingmanager.identity.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.repository.read.parking_manager.UserSessionReadRepository;
import rw.misic.parkingmanager.identity.repository.write.parking_manager.UserSessionWriteRepository;
import rw.misic.parkingmanager.identity.service.common.UserSessionLookupService;

import java.util.Date;
import java.util.Optional;

@Component
public class UserSessionLogoutListener {

    private static final Logger log = LoggerFactory.getLogger(UserSessionLogoutListener.class);

    private final UserSessionReadRepository readRepo;
    private final UserSessionWriteRepository writeRepo;
    private final UserSessionLookupService lookupService;

    public UserSessionLogoutListener(
            UserSessionReadRepository readRepo,
            UserSessionWriteRepository writeRepo,
            UserSessionLookupService lookupService
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.lookupService = lookupService;
    }

    @EventListener
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void onLogout(SessionLogoutEvent event) {
        Optional<UserSession> maybe = readRepo.findById(event.sessionId());
        if (maybe.isEmpty()) {
            log.debug("logout event for unknown session {} — ignoring", event.sessionId());
            return;
        }
        UserSession s = maybe.get();
        if (!s.isActive()) {
            log.debug("session {} already inactive — logout is idempotent", s.getId());
            return;
        }
        s.setActive(false);
        s.setSessionEnds(new Date());
        writeRepo.save(s);
        lookupService.evict(s.getId());
        log.info("session {} logged out for userId={}", s.getId(), s.getUserId());
    }
}
