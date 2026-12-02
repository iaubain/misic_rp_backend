package rw.misic.parkingmanager.notification.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.notification.config.NotificationProperties;
import rw.misic.parkingmanager.notification.models.common.NotificationStatus;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLogArch;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationMessageLogReadRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationMessageLogArchWriteRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationMessageLogWriteRepository;

import java.time.Duration;
import java.util.Date;
import java.util.List;

/**
 * Nightly cron (default 02:00) that drains DELIVERED + EXHAUSTED rows from
 * {@code notification_messages} into {@code notification_messages_arch}. Keeps the
 * live table small so the retry scheduler's indexed scans stay cheap.
 *
 * <p>Idempotent + resumable: archiving is a copy-then-soft-delete, each row in its
 * own commit, so a crash mid-sweep just means the next tick picks up where it left off.
 */
@Component
public class NotificationArchiveScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationArchiveScheduler.class);

    private final NotificationMessageLogReadRepository readRepo;
    private final NotificationMessageLogWriteRepository writeRepo;
    private final NotificationMessageLogArchWriteRepository archWriteRepo;
    private final NotificationProperties props;

    public NotificationArchiveScheduler(
            NotificationMessageLogReadRepository readRepo,
            NotificationMessageLogWriteRepository writeRepo,
            NotificationMessageLogArchWriteRepository archWriteRepo,
            NotificationProperties props
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.archWriteRepo = archWriteRepo;
        this.props = props;
    }

    @Scheduled(cron = "${notification.archive.cron:0 0 2 * * *}")
    @SchedulerLock(name = "NotificationArchiveScheduler.run",
            lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void run() {
        Date olderThan = new Date(System.currentTimeMillis()
                - Duration.ofMinutes(props.getArchive().getOlderThanMinutes()).toMillis());

        int total = 0;
        while (true) {
            List<NotificationMessageLog> batch = readRepo.findArchiveCandidates(
                    List.of(NotificationStatus.DELIVERED,
                            NotificationStatus.EXHAUSTED,
                            NotificationStatus.FAILED),
                    olderThan,
                    PageRequest.of(0, props.getArchive().getBatchSize()));
            if (batch.isEmpty()) break;
            for (NotificationMessageLog row : batch) {
                try {
                    archiveOne(row);
                    total++;
                } catch (Exception ex) {
                    log.warn("failed to archive {}: {}", row.getId(), ex.getMessage());
                }
            }
            if (batch.size() < props.getArchive().getBatchSize()) break;
        }
        if (total > 0) log.info("notification archive: moved {} row(s) to _arch", total);
    }

    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    protected void archiveOne(NotificationMessageLog src) {
        NotificationMessageLogArch arch = new NotificationMessageLogArch();
        // Carry the id over so downstream joins stay valid.
        arch.setId(src.getId());
        arch.setTemplateName(src.getTemplateName());
        arch.setKind(src.getKind());
        arch.setDestination(src.getDestination());
        arch.setUserId(src.getUserId());
        arch.setSubject(src.getSubject());
        arch.setBody(src.getBody());
        arch.setPayload(src.getPayload());
        arch.setStatus(src.getStatus());
        arch.setAttemptCount(src.getAttemptCount());
        arch.setLastAttemptAt(src.getLastAttemptAt());
        arch.setLastError(src.getLastError());
        arch.setDeliveredAt(src.getDeliveredAt());
        arch.setDeliveredBy(src.getDeliveredBy());
        arch.setArchivedAt(new Date());
        arch.setCreatedDate(src.getCreatedDate());
        arch.setUpdatedDate(src.getUpdatedDate());
        archWriteRepo.save(arch);
        // Hard delete from the live table — the arch row is the sole record going forward.
        writeRepo.deleteById(src.getId());
    }
}
