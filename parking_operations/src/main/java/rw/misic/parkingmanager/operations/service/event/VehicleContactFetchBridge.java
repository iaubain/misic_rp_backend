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
 * Fires an async refresh of the owner-contact cache on every park-in and park-out. Result lands
 * in {@link VehicleContactResultListener} which upserts {@code vehicle_owner_contacts} iff the
 * upstream returned a non-empty array.
 *
 * <p>Independent of the notify flag — we want the cache primed even when SMS is turned off,
 * so flipping notify back on finds the latest contact ready to use.
 */
@Component
public class VehicleContactFetchBridge {

    private static final Logger log = LoggerFactory.getLogger(VehicleContactFetchBridge.class);

    /** Correlation prefix so the result listener can tell contact responses from balance/billing. */
    public static final String CORR_PREFIX = "contact:";

    private final ParkingLogReadRepository readRepo;
    private final IntegrationUtil integration;

    public VehicleContactFetchBridge(ParkingLogReadRepository readRepo, IntegrationUtil integration) {
        this.readRepo = readRepo;
        this.integration = integration;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onParkIn(ParkInInitiatedEvent event) {
        fetchFor(event.parkingLogId(), "PARK_IN");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onParkOut(ChargeCalculatedEvent event) {
        fetchFor(event.parkingLogId(), "PARK_OUT");
    }

    private void fetchFor(String parkingLogId, String trigger) {
        try {
            ParkingLog pl = readRepo.findById(parkingLogId).orElse(null);
            if (pl == null || pl.getVehicleNumberPlate() == null) {
                log.debug("{}[{}]: log/plate missing — skipping contact fetch", trigger, parkingLogId);
                return;
            }
            Map<String, Object> ctx = new LinkedHashMap<>();
            ctx.put("plateNumber", pl.getVehicleNumberPlate());
            integration.invokeAsync(
                    ParkingIntegrationTemplatesSeeder.TPL_GET_CONTACT, ctx,
                    CORR_PREFIX + pl.getVehicleNumberPlate());
            log.info("{}[{}]: requested contact fetch for plate {}", trigger, pl.getId(), pl.getVehicleNumberPlate());
        } catch (Exception ex) {
            // Contact cache refresh is a best-effort side-effect — never block park-in/out on it.
            log.warn("{}[{}]: contact fetch failed softly: {}", trigger, parkingLogId, ex.getMessage());
        }
    }
}
