package rw.misic.parkingmanager.notification.service.loader;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationTemplateReadRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Exposes template drift on {@code /management/health} as a component called
 * {@code notificationTemplates}. For each {@link NotificationTemplateSeeder#DEFAULTS}
 * entry the indicator checks:
 * <ul>
 *   <li>the row exists</li>
 *   <li>the row is enabled</li>
 * </ul>
 * Reports {@code UP} when both are true for every default; {@code DOWN} otherwise with
 * the offending names grouped by reason — surfaces ops-induced disables or deletes.
 */
@Component("notificationTemplates")
public class NotificationTemplateHealthIndicator implements HealthIndicator {

    private final NotificationTemplateReadRepository readRepo;

    public NotificationTemplateHealthIndicator(NotificationTemplateReadRepository readRepo) {
        this.readRepo = readRepo;
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public Health health() {
        List<String> missing = new ArrayList<>();
        List<String> disabled = new ArrayList<>();
        List<String> present = new ArrayList<>();

        for (NotificationTemplateSeeder.Default d : NotificationTemplateSeeder.DEFAULTS) {
            Optional<NotificationTemplate> maybe = readRepo.findByName(d.name());
            if (maybe.isEmpty()) {
                missing.add(d.name());
            } else if (!maybe.get().isEnabled()) {
                disabled.add(d.name());
            } else {
                present.add(d.name());
            }
        }

        Health.Builder b = (missing.isEmpty() && disabled.isEmpty())
                ? Health.up()
                : Health.down();
        b.withDetail("expected", NotificationTemplateSeeder.DEFAULTS.size())
         .withDetail("present", present);
        if (!missing.isEmpty()) b.withDetail("missing", missing);
        if (!disabled.isEmpty()) b.withDetail("disabled", disabled);
        return b.build();
    }
}
