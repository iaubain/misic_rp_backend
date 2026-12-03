package rw.misic.parkingmanager.payment.config;

import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables @Scheduled + reuses the global ShedLock LockProvider defined in parking_operations
 * (one LockProvider across the app is enough).
 */
@Configuration
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
public class PaymentSchedulingConfig {
}
