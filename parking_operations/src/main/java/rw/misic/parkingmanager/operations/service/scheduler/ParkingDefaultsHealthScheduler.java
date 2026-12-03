package rw.misic.parkingmanager.operations.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.operations.service.loader.ParkingDefaultsSeeder;

/**
 * Daily check that the canonical VehicleType / Tariff / parking_defaults rows still exist;
 * re-creates any that have been deleted. The seeder is idempotent — unchanged rows are
 * no-ops, so running this is cheap.
 */
@Component
public class ParkingDefaultsHealthScheduler {

    private static final Logger log = LoggerFactory.getLogger(ParkingDefaultsHealthScheduler.class);

    private final ParkingDefaultsSeeder seeder;

    public ParkingDefaultsHealthScheduler(ParkingDefaultsSeeder seeder) {
        this.seeder = seeder;
    }

    @Scheduled(cron = "${parking-operations.defaults.scheduler-cron:0 15 2 * * *}")
    @SchedulerLock(name = "ParkingDefaultsHealthScheduler.check",
            lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void check() {
        try {
            seeder.seedVehicleTypesAndTariffs();
            seeder.seedRuntimeDefaults();
        } catch (Exception ex) {
            log.warn("defaults health check failed softly: {}", ex.getMessage());
        }
    }
}
