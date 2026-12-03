package rw.misic.parkingmanager.notification.service.loader;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationProvider;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationProviderReadRepository;
import rw.misic.parkingmanager.notification.service.common.NotificationRegistry;
import rw.misic.parkingmanager.notification.service.sender.EmailNotificationSender;
import rw.misic.parkingmanager.notification.service.sender.FirebaseNotificationSender;
import rw.misic.parkingmanager.notification.service.sender.KafkaNotificationSender;
import rw.misic.parkingmanager.notification.service.sender.NotificationSender;
import rw.misic.parkingmanager.notification.service.sender.SmsNotificationSender;
import rw.misic.parkingmanager.notification_util.NotificationKind;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the {@link NotificationRegistry} from the {@code notification_providers} table.
 * Runs once at startup (@PostConstruct) and again every time the refresh scheduler ticks.
 * Only enabled rows contribute senders; disabling a row + waiting one refresh cycle
 * effectively removes it from the round-robin.
 */
@Component
public class NotificationProviderLoader {

    private static final Logger log = LoggerFactory.getLogger(NotificationProviderLoader.class);

    private final NotificationProviderReadRepository repo;
    private final NotificationRegistry registry;
    private final IntegrationUtil integration;

    public NotificationProviderLoader(NotificationProviderReadRepository repo,
                                      NotificationRegistry registry,
                                      IntegrationUtil integration) {
        this.repo = repo;
        this.registry = registry;
        this.integration = integration;
    }

    @PostConstruct
    public void onStartup() {
        refresh();
    }

    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public void refresh() {
        for (NotificationKind kind : NotificationKind.values()) {
            List<NotificationProvider> rows = repo.findByKindAndEnabledTrueOrderByPriorityAscNameAsc(kind);
            List<NotificationSender> senders = new ArrayList<>(rows.size());
            for (NotificationProvider row : rows) {
                try {
                    senders.add(build(row));
                } catch (Exception ex) {
                    log.warn("skipped provider {} ({}): {}", row.getName(), row.getKind(), ex.getMessage());
                }
            }
            registry.replacePool(kind, senders);
            log.debug("registry[{}] now has {} sender(s)", kind, senders.size());
        }
    }

    private NotificationSender build(NotificationProvider row) {
        return switch (row.getKind()) {
            case EMAIL    -> new EmailNotificationSender(row.getName(), row.getConfiguration());
            case FIREBASE -> new FirebaseNotificationSender(row.getName(), row.getConfiguration());
            case KAFKA    -> new KafkaNotificationSender(row.getName(), row.getConfiguration());
            case SMS      -> new SmsNotificationSender(row.getName(), row.getConfiguration(), integration);
        };
    }
}
