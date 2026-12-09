package rw.misic.parkingmanager.identity.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserSessionReadRepository
        extends ReadOnlyRepository<UserSession, String>, FilterableRepository<UserSession> {

    Optional<UserSession> findFirstByUserIdAndActiveTrueOrderBySessionStartsDesc(String userId);

    List<UserSession> findAllByUserIdOrderBySessionStartsDesc(String userId);

    List<UserSession> findAllByUserIdAndActiveTrueAndIdNot(String userId, String excludeId);

    List<UserSession> findAllByUserIdAndActiveTrueAndSessionStartsLessThan(String userId, Date startedBefore);

    /**
     * Picks sessions ready to move into {@code user_sessions_arch}:
     *   - {@code active = false} AND the row hasn't been touched since {@code killedOlderThan},
     *     i.e. there's been a grace period after the kill for any in-flight callback to finish; OR
     *   - {@code active = true} but {@code sessionStarts <= expiredOlderThan} — the session
     *     is so old that its refresh window has elapsed and it can never be reused.
     *
     * Ordered oldest-first so we drain steadily.
     */
    @Query("""
            select s from UserSession s
             where s.deletedAt is null
               and (
                    (s.active = false
                      and coalesce(s.sessionEnds, s.updatedDate, s.sessionStarts) <= :killedOlderThan)
                 or (s.active = true
                      and s.sessionStarts <= :expiredOlderThan)
               )
             order by coalesce(s.sessionEnds, s.updatedDate, s.sessionStarts) asc
            """)
    List<UserSession> findArchiveCandidates(
            @Param("killedOlderThan") Date killedOlderThan,
            @Param("expiredOlderThan") Date expiredOlderThan,
            Pageable pageable);

    /** Paginated scan of currently-active sessions — used by the location-probe scheduler. */
    @Query("""
            select s from UserSession s
             where s.deletedAt is null
               and s.active = true
             order by s.sessionStarts asc
            """)
    List<UserSession> findActivePaged(Pageable pageable);

    /** Count of active sessions — used by the probe scheduler to compute total pages. */
    @Query("""
            select count(s) from UserSession s
             where s.deletedAt is null
               and s.active = true
            """)
    long countActive();

    /**
     * Fetch just the {@code locationProfile} column for a given session. Uncached on
     * purpose — operators flip this via direct SQL, so caching would mean the mobile
     * doesn't pick up a profile change until the next session-cache eviction.
     */
    @Query("""
            select s.locationProfile from UserSession s
             where s.id = :sessionId
               and s.deletedAt is null
            """)
    java.util.Optional<String> findLocationProfileById(@Param("sessionId") String sessionId);
}
