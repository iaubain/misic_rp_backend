package rw.misic.parkingmanager.identity.service.common;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.identity.models.common.UserSessionDto;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.repository.read.parking_manager.UserSessionReadRepository;
import rw.misic.parkingmanager.identity.repository.write.parking_manager.UserSessionWriteRepository;
import rw.misic.parkingmanager.identity.service.event.SessionLogoutEvent;
import rw.misic.parkingmanager.identity.service.event.SuccessfulAuthenticationEvent;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.Date;

@Service
public class UserSessionServiceImpl
        extends AbstractCrudService<UserSession, String, UserSessionDto>
        implements UserSessionService {

    private final ApplicationEventPublisher events;
    private final UserSessionLookupService lookup;

    public UserSessionServiceImpl(
            UserSessionWriteRepository writeRepo,
            UserSessionReadRepository readRepo,
            ApplicationEventPublisher events,
            UserSessionLookupService lookup
    ) {
        super(writeRepo, readRepo, readRepo);
        this.events = events;
        this.lookup = lookup;
    }

    @Override
    public UserSession create(RequestBaseData ctx, UserSessionDto request) {
        UserSession saved = super.create(ctx, request);
        events.publishEvent(new SuccessfulAuthenticationEvent(
                saved.getUserId(), saved.getId(), saved.getSessionStarts()));
        return saved;
    }

    @Override
    protected UserSession toEntity(UserSessionDto request) {
        UserSession s = new UserSession();
        s.setUserId(request.userId());
        s.setUsername(request.username());
        s.setDeployment(request.deployment());
        s.setProfile(request.profile());
        s.setRole(request.role());
        s.setSessionStarts(request.sessionStarts() != null ? request.sessionStarts() : new Date());
        s.setSessionEnds(request.sessionEnds());
        s.setActive(request.active() == null || request.active());
        s.setSessionTokens(request.sessionTokens());
        s.setDevice(extractFirebaseToken(request.device(), s));
        return s;
    }

    @Override
    protected void applyUpdate(UserSession existing, UserSessionDto request) {
        if (request.userId() != null) existing.setUserId(request.userId());
        if (request.username() != null) existing.setUsername(request.username());
        if (request.deployment() != null) existing.setDeployment(request.deployment());
        if (request.profile() != null) existing.setProfile(request.profile());
        if (request.role() != null) existing.setRole(request.role());
        if (request.sessionStarts() != null) existing.setSessionStarts(request.sessionStarts());
        if (request.sessionEnds() != null) existing.setSessionEnds(request.sessionEnds());
        if (request.active() != null) existing.setActive(request.active());
        if (request.sessionTokens() != null) existing.setSessionTokens(request.sessionTokens());
        if (request.device() != null) existing.setDevice(extractFirebaseToken(request.device(), existing));
    }

    /**
     * The device payload may carry {@code firebaseToken} — pull it out into its own column
     * and strip it from the JSON so responses echoing the device block don't leak it.
     */
    private static JsonNode extractFirebaseToken(JsonNode device, UserSession target) {
        if (device == null) return null;
        JsonNode fb = device.get("firebaseToken");
        if (fb != null && !fb.isNull()) {
            target.setFirebaseToken(fb.asString());
            if (device instanceof ObjectNode obj) {
                obj.remove("firebaseToken");
            }
        }
        return device;
    }

    @Override
    protected String entityName() {
        return "UserSession";
    }

    @Override
    public void killSession(RequestBaseData ctx, String sessionId) {
        events.publishEvent(new SessionLogoutEvent(sessionId));
    }

    @Override
    public UserSession updateFirebaseToken(RequestBaseData ctx, String sessionId, String firebaseToken) {
        UserSession s = writeRepo.findById(sessionId)
                .orElseThrow(() -> ResourceNotFoundException.of("UserSession", sessionId));
        s.setFirebaseToken(firebaseToken);
        stampUpdated(s, ctx);
        UserSession saved = writeRepo.save(s);
        // SessionPrincipal (cached) carries firebaseToken → evict so the next lookup sees the rotation.
        lookup.evict(sessionId);
        return saved;
    }

    @Override
    public UserSession endSession(RequestBaseData ctx, String id) {
        UserSession s = getById(ctx, id);
        s.setActive(false);
        s.setSessionEnds(new Date());
        stampUpdated(s, ctx);
        return writeRepo.save(s);
    }
}
