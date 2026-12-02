package rw.misic.parkingmanager.notification.service.loader;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Polls the provider table every {@code notification.refresh-interval-ms}.
 *
 * <p><b>Intentionally NOT ShedLocked</b> — each app instance owns its own in-memory
 * {@code NotificationRegistry} and needs to independently refresh it. A cluster-wide
 * lock would leave N-1 instances with a stale pool and re-introduce the exact
 * send-to-disabled-provider bug this scheduler exists to prevent.
 */
@Component
public class NotificationProviderRefreshScheduler {

    private final NotificationProviderLoader loader;

    public NotificationProviderRefreshScheduler(NotificationProviderLoader loader) {
        this.loader = loader;
    }

    @Scheduled(fixedDelayString = "${notification.refresh-interval-ms:30000}",
            initialDelayString = "${notification.refresh-interval-ms:30000}")
    public void tick() {
        loader.refresh();
    }
}
