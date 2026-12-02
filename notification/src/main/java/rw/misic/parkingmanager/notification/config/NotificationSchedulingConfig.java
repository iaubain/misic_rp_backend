package rw.misic.parkingmanager.notification.config;

import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables @Scheduled + reuses the global ShedLock provider defined in the parking
 * operations module (single {@code LockProvider} bean is enough for the whole app).
 */
@Configuration
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
public class NotificationSchedulingConfig {
}
