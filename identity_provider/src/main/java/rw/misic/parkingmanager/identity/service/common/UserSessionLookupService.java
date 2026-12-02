package rw.misic.parkingmanager.identity.service.common;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.models.common.SessionPrincipal;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.repository.read.parking_manager.UserSessionReadRepository;
import tools.jackson.databind.JsonNode;

/**
 * Cacheable sessionId → SessionPrincipal lookup. Used by authorisation paths
 * (e.g. role-based checks in services) to avoid re-fetching the UserSession
 * row on every call. Logout + end-session paths must evict.
 */
@Service
public class UserSessionLookupService {

    public static final String CACHE_NAME = "session-by-id";

    private final UserSessionReadRepository readRepo;

    public UserSessionLookupService(UserSessionReadRepository readRepo) {
        this.readRepo = readRepo;
    }

    @Cacheable(value = CACHE_NAME, key = "#sessionId")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public SessionPrincipal findPrincipal(String sessionId) {
        UserSession s = readRepo.findById(sessionId).orElse(null);
        if (s == null) return null;
        return new SessionPrincipal(
                s.getId(),
                s.getUserId(),
                readInt(s.getRole(), "id"),
                readString(s.getRole(), "name"),
                readString(s.getProfile(), "names"),
                readString(s.getProfile(), "msisdn"),
                s.isActive(),
                s.getFirebaseToken()
        );
    }

    @CacheEvict(value = CACHE_NAME, key = "#sessionId")
    public void evict(String sessionId) {
        // cache-eviction only; nothing else to do
    }

    private static Integer readInt(JsonNode node, String key) {
        if (node == null) return null;
        JsonNode v = node.get(key);
        if (v == null || v.isNull()) return null;
        try { return Integer.parseInt(v.asText()); } catch (NumberFormatException e) { return null; }
    }

    private static String readString(JsonNode node, String key) {
        if (node == null) return null;
        JsonNode v = node.get(key);
        return v == null || v.isNull() ? null : v.asText();
    }
}
