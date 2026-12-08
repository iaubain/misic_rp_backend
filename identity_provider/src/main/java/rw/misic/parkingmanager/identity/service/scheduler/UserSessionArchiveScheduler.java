package rw.misic.parkingmanager.identity.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.config.AuthProperties;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSessionArch;
import rw.misic.parkingmanager.identity.repository.read.parking_manager.UserSessionReadRepository;
import rw.misic.parkingmanager.identity.repository.write.parking_manager.UserSessionArchWriteRepository;
import rw.misic.parkingmanager.identity.repository.write.parking_manager.UserSessionWriteRepository;

import java.time.Duration;
import java.util.Date;
import java.util.List;

/**
 * Cron that drains killed / long-expired sessions from {@code user_sessions} into
 * {@code user_sessions_arch}. Keeps the live table small so bearer-token validations
 * (one lookup-by-sid per authenticated request) stay fast.
 *
 * <p>Two archival paths, both sharing a grace horizon:
 * <ul>
 *   <li>{@code KILLED} — {@code active = false} and the kill happened more than
 *       {@code olderThanMinutes} ago. The grace lets any async callback finish
 *       referencing the session before we move the row.</li>
 *   <li>{@code EXPIRED} — {@code active = true} but {@code sessionStarts} is older
 *       than {@code refreshTokenTtl + expiredSlackMinutes}. These are abandoned
 *       sessions that never had a {@code /sessions/{id}/kill} called; the refresh
 *       window has elapsed, so they're dead-in-all-but-flag.</li>
 * </ul>
 *
 * <p>Idempotent + resumable: copy-then-hard-delete, each row in its own TX, so a
 * crash mid-sweep just means the next tick resumes.
 */
@Component
public class UserSessionArchiveScheduler {

    private static final Logger log = LoggerFactory.getLogger(UserSessionArchiveScheduler.class);

    private static final String REASON_KILLED  = "KILLED";
    private static final String REASON_EXPIRED = "EXPIRED";

    private final UserSessionReadRepository readRepo;
    private final UserSessionWriteRepository writeRepo;
    private final UserSessionArchWriteRepository archWriteRepo;
    private final AuthProperties props;

    public UserSessionArchiveScheduler(UserSessionReadRepository readRepo,
                                       UserSessionWriteRepository writeRepo,
                                       UserSessionArchWriteRepository archWriteRepo,
                                       AuthProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.archWriteRepo = archWriteRepo;
        this.props = props;
    }

    @Scheduled(cron = "${identity.auth.archive.cron:0 15 2 * * *}")
    @SchedulerLock(name = "UserSessionArchiveScheduler.run",
            lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void run() {
        AuthProperties.Archive cfg = props.getArchive();
        long nowMs = System.currentTimeMillis();

        Date killedOlderThan = new Date(nowMs - Duration.ofMinutes(cfg.getOlderThanMinutes()).toMillis());

        // "Expired" slack = explicit minutes, else reuse the same grace as killed.
        int slack = cfg.getExpiredSlackMinutes() > 0 ? cfg.getExpiredSlackMinutes() : cfg.getOlderThanMinutes();
        Date expiredOlderThan = new Date(nowMs
                - Duration.ofMinutes(props.getRefreshTokenTtlMinutes()).toMillis()
                - Duration.ofMinutes(slack).toMillis());

        int totalKilled = 0, totalExpired = 0;
        while (true) {
            List<UserSession> batch = readRepo.findArchiveCandidates(
                    killedOlderThan, expiredOlderThan,
                    PageRequest.of(0, cfg.getBatchSize()));
            if (batch.isEmpty()) break;
            for (UserSession row : batch) {
                try {
                    String reason = row.isActive() ? REASON_EXPIRED : REASON_KILLED;
                    archiveOne(row, reason);
                    if (REASON_KILLED.equals(reason)) totalKilled++; else totalExpired++;
                } catch (Exception ex) {
                    log.warn("failed to archive session {}: {}", row.getId(), ex.getMessage());
                }
            }
            if (batch.size() < cfg.getBatchSize()) break;
        }
        if (totalKilled + totalExpired > 0) {
            log.info("session archive: moved {} row(s) to user_sessions_arch (killed={}, expired={})",
                    totalKilled + totalExpired, totalKilled, totalExpired);
        }
    }

    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    protected void archiveOne(UserSession src, String reason) {
        UserSessionArch arch = new UserSessionArch();
        // Preserve the id so trailing FK references (parking_logs.park_in_session_id, etc.)
        // still resolve after a UNION-style read.
        arch.setId(src.getId());
        arch.setUserId(src.getUserId());
        arch.setUsername(src.getUsername());
        arch.setSessionSecret(src.getSessionSecret());
        arch.setSessionSalt(src.getSessionSalt());
        arch.setDeployment(src.getDeployment());
        arch.setProfile(src.getProfile());
        arch.setRole(src.getRole());
        arch.setSessionStarts(src.getSessionStarts());
        arch.setSessionEnds(src.getSessionEnds());
        arch.setActive(src.isActive());
        arch.setSessionTokens(src.getSessionTokens());
        arch.setDevice(src.getDevice());
        arch.setFirebaseToken(src.getFirebaseToken());
        arch.setArchivedAt(new Date());
        arch.setArchiveReason(reason);
        arch.setCreatedDate(src.getCreatedDate());
        arch.setUpdatedDate(src.getUpdatedDate());
        arch.setCreatedBy(src.getCreatedBy());
        arch.setUpdatedBy(src.getUpdatedBy());
        archWriteRepo.save(arch);
        writeRepo.deleteById(src.getId());
    }
}
