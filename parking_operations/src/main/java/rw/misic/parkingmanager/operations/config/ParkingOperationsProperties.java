package rw.misic.parkingmanager.operations.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "parking-operations")
@Getter
@Setter
public class ParkingOperationsProperties {

    private Inspection inspection = new Inspection();
    private Verification verification = new Verification();
    private Archive archive = new Archive();
    private Billing billing = new Billing();

    @Getter
    @Setter
    public static class Inspection {
        /** Period between inspection prompts for an ongoing parking log. */
        private int intervalMinutes = 30;
        /** Window to respond to an inspection prompt before it times out. */
        private int dueMinutes = 5;
        /** How many due inspections the cron pulls per firing. */
        private int batchSize = 12;
    }

    @Getter
    @Setter
    public static class Verification {
        /** Window for the existing user to respond to a verification inspection. */
        private int timeoutMinutes = 1;
    }

    @Getter
    @Setter
    public static class Archive {
        /** Completed logs older than this are moved to the arch table. */
        private int parkingLogAgeDays = 2;
        /** Closed inspections older than this are moved to the arch table. */
        private int inspectionAgeDays = 2;
    }

    @Getter
    @Setter
    public static class Billing {
        /**
         * Fallback {@code parkingId} tag used on {@code misic-record-parking-billing} payloads
         * when the park-out session doesn't carry a {@code deployment.zone.id} (i.e. legacy
         * sessions created before deployment stamping). The normal path reads the agent's
         * zone id straight off the session.
         */
        private String parkingId = "128";
        /** Fallback vehicle brand when the parking log doesn't carry one. */
        private String fallbackBrandName = "unknown";
        /** Minimum age before pre-archive retry picks up an un-recorded billing row. */
        private int preArchiveRetryAfterMinutes = 10;
        /** How many rows the pre-archive retry scheduler picks per firing. */
        private int preArchiveRetryBatchSize = 50;
    }
}
