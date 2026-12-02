package rw.misic.parkingmanager.notification.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.notification.config.NotificationProperties;
import rw.misic.parkingmanager.notification.models.common.NotificationStatus;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationMessageLogReadRepository;
import rw.misic.parkingmanager.notification.service.common.NotificationDispatcher;

import java.time.Duration;
import java.util.Date;
import java.util.List;

/**
 * Picks PENDING rows created within the lookback window whose attempt_count is still
 * below the cap, and asks the dispatcher to re-attempt. Rows older than the lookback
 * stay PENDING forever — they're easy to find on a dashboard and never get silently
 * resurrected. The dispatcher flips {@code attempt_count ≥ maxAttempts} to EXHAUSTED.
 */
@Component
public class NotificationRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetryScheduler.class);

    private final NotificationMessageLogReadRepository readRepo;
    private final NotificationDispatcher dispatcher;
    private final NotificationProperties props;

    public NotificationRetryScheduler(
            NotificationMessageLogReadRepository readRepo,
            NotificationDispatcher dispatcher,
            NotificationProperties props
    ) {
        this.readRepo = readRepo;
        this.dispatcher = dispatcher;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${notification.retry.scheduler-fixed-delay-ms:60000}",
            initialDelayString = "${notification.retry.scheduler-fixed-delay-ms:60000}")
    @SchedulerLock(name = "NotificationRetryScheduler.tick",
            lockAtMostFor = "PT5M", lockAtLeastFor = "PT10S")
    public void tick() {
        Date since = new Date(System.currentTimeMillis()
                - Duration.ofMinutes(props.getRetry().getLookbackMinutes()).toMillis());
        List<NotificationMessageLog> candidates = readRepo.findRetryCandidates(
                NotificationStatus.PENDING,
                since,
                props.getRetry().getMaxAttempts(),
                PageRequest.of(0, props.getRetry().getBatchSize()));
        if (candidates.isEmpty()) return;
        log.info("notification retry: picked {} PENDING rows", candidates.size());
        for (NotificationMessageLog row : candidates) {
            try {
                dispatcher.deliver(row);
            } catch (Exception ex) {
                log.warn("retry deliver for {} threw: {}", row.getId(), ex.getMessage());
            }
        }
    }
}
