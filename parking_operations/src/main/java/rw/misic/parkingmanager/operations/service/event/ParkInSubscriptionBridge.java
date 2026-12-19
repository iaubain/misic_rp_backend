package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.service.loader.ParkingIntegrationTemplatesSeeder;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * On {@link ParkInInitiatedEvent}, fires an async {@code misic-subscription-inquiry} call in
 * parallel with the debt fetch. Result flows back through
 * {@link ParkingIntegrationResultBridge} as a {@code parking.ops.subscription} event.
 */
@Component
public class ParkInSubscriptionBridge {

    private static final Logger log = LoggerFactory.getLogger(ParkInSubscriptionBridge.class);

    private final ParkingLogReadRepository readRepo;
    private final IntegrationUtil integration;

    public ParkInSubscriptionBridge(ParkingLogReadRepository readRepo, IntegrationUtil integration) {
        this.readRepo = readRepo;
        this.integration = integration;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(ParkInInitiatedEvent event) {
        ParkingLog pl = readRepo.findById(event.parkingLogId()).orElse(null);
        if (pl == null || pl.getVehicleNumberPlate() == null) {
            log.warn("ParkInInitiated[{}]: log missing or plate null — skipping subscription inquiry",
                    event.parkingLogId());
            return;
        }
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("plateNumber", pl.getVehicleNumberPlate());
        integration.invokeAsync(ParkingIntegrationTemplatesSeeder.TPL_SUBSCRIPTION_INQUIRY, ctx, pl.getId());
        log.info("ParkInInitiated[{}]: requested subscription inquiry for plate {}",
                pl.getId(), pl.getVehicleNumberPlate());
    }
}
