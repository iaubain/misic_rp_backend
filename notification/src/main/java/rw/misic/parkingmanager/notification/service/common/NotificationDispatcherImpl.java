package rw.misic.parkingmanager.notification.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.notification.config.NotificationProperties;
import rw.misic.parkingmanager.notification.models.common.NotificationMessage;
import rw.misic.parkingmanager.notification.models.common.NotificationResult;
import rw.misic.parkingmanager.notification.models.common.NotificationStatus;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationMessageLogWriteRepository;
import rw.misic.parkingmanager.notification.service.sender.NotificationSender;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

@Service
public class NotificationDispatcherImpl implements NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcherImpl.class);

    private final NotificationRegistry registry;
    private final NotificationMessageLogWriteRepository writeRepo;
    private final NotificationProperties props;

    public NotificationDispatcherImpl(
            NotificationRegistry registry,
            NotificationMessageLogWriteRepository writeRepo,
            NotificationProperties props
    ) {
        this.registry = registry;
        this.writeRepo = writeRepo;
        this.props = props;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void deliver(NotificationMessageLog row) {
        if (row.getStatus() != NotificationStatus.PENDING) {
            log.debug("skip delivery for {} — status={}", row.getId(), row.getStatus());
            return;
        }

        NotificationMessage msg = new NotificationMessage(
                row.getDestination(),
                row.getSubject(),
                row.getBody(),
                row.getPayload(),
                row.getUserId(),
                row.getTemplateName());

        // Cross-provider failover: try round-robin pick first, then rotate through the rest
        // once (so one attempt_count increment can cover the whole kind pool).
        List<NotificationSender> pool = registry.snapshot(row.getKind());
        if (pool.isEmpty()) {
            // Template asked for a kind with no functional provider configured — call it a day.
            // No amount of retrying produces a provider; operators must add one, and when they
            // do, future messages succeed. This one is terminal.
            stampFailure(row, "no " + row.getKind() + " provider available", true);
            return;
        }
        NotificationSender first = registry.next(row.getKind());
        List<NotificationSender> attemptOrder = new ArrayList<>();
        attemptOrder.add(first);
        for (NotificationSender s : pool) {
            if (s != first) attemptOrder.add(s);
        }

        String lastError = null;
        boolean anyPermanent = false;
        for (NotificationSender sender : attemptOrder) {
            NotificationResult result;
            try {
                result = sender.send(msg);
            } catch (Exception ex) {
                result = NotificationResult.fail(sender.name(), ex.getMessage());
            }
            if (result.success()) {
                stampSuccess(row, sender.name());
                return;
            }
            if (result.permanent()) anyPermanent = true;
            lastError = "[" + sender.name() + "] " + result.errorMessage();
            log.debug("delivery via {} failed for {} (permanent={}): {}",
                    sender.name(), row.getId(), result.permanent(), lastError);
        }
        stampFailure(row, lastError, anyPermanent);
    }

    private void stampSuccess(NotificationMessageLog row, String providerName) {
        row.setStatus(NotificationStatus.DELIVERED);
        row.setDeliveredAt(new Date());
        row.setDeliveredBy(providerName);
        row.setAttemptCount(row.getAttemptCount() + 1);
        row.setLastAttemptAt(new Date());
        row.setLastError(null);
        writeRepo.save(row);
        log.info("delivered {} via {} ({}, user={})",
                row.getId(), providerName, row.getKind(), row.getUserId());
    }

    /**
     * @param permanent true when at least one sender in this attempt reported a non-recoverable
     *                  error (bad token, auth, malformed payload). Skips the retry queue entirely.
     */
    private void stampFailure(NotificationMessageLog row, String error, boolean permanent) {
        row.setAttemptCount(row.getAttemptCount() + 1);
        row.setLastAttemptAt(new Date());
        row.setLastError(truncate(error, 1000));
        if (permanent) {
            row.setStatus(NotificationStatus.FAILED);
            log.warn("failed {} permanently after 1 attempt, last_error={}",
                    row.getId(), row.getLastError());
        } else if (row.getAttemptCount() >= props.getRetry().getMaxAttempts()) {
            row.setStatus(NotificationStatus.EXHAUSTED);
            log.warn("exhausted {} after {} attempts, last_error={}",
                    row.getId(), row.getAttemptCount(), row.getLastError());
        }
        writeRepo.save(row);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
