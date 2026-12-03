package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.operations.models.database.parking_manager.VehicleOwnerContact;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.VehicleOwnerContactWriteRepository;
import rw.misic.parkingmanager.operations.service.loader.ParkingIntegrationTemplatesSeeder;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;
import tools.jackson.databind.JsonNode;

import java.util.Date;
import java.util.Objects;
import java.util.Set;

/**
 * Receives the response for {@code misic-get-vehicle-contact} and upserts the volatile
 * {@code vehicle_owner_contacts} row. Empty / non-array / failed responses are ignored so
 * the previous known-good contact stays in place.
 *
 * <p>Correlation shape: {@code "contact:<plate>"} (see {@link VehicleContactFetchBridge}).
 */
@Component
public class VehicleContactResultListener implements DomainEventHandler<IntegrationCallResult> {

    private static final Logger log = LoggerFactory.getLogger(VehicleContactResultListener.class);

    private final VehicleOwnerContactWriteRepository writeRepo;

    public VehicleContactResultListener(VehicleOwnerContactWriteRepository writeRepo) {
        this.writeRepo = writeRepo;
    }

    @Override public Set<String> acceptedTypes() { return Set.of("integration.call.result"); }
    @Override public Class<IntegrationCallResult> payloadType() { return IntegrationCallResult.class; }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void handle(DomainEvent<IntegrationCallResult> event) {
        IntegrationCallResult r = event.data();
        if (r == null || !Objects.equals(r.templateName(), ParkingIntegrationTemplatesSeeder.TPL_GET_CONTACT)) {
            return;
        }
        String plate = extractPlate(r.correlationId());
        if (plate == null) {
            log.warn("contact result has unexpected correlationId '{}' — ignoring", r.correlationId());
            return;
        }
        if (!r.success()) {
            log.warn("contact fetch for plate {} failed: {} {}", plate, r.errorCode(), r.errorMessage());
            return;
        }
        JsonNode addresses = parseArray(r.responseBody());
        if (addresses == null || !addresses.isArray() || addresses.isEmpty()) {
            log.info("contact fetch for plate {} returned empty — keeping previous cached value", plate);
            return;
        }

        VehicleOwnerContact existing = writeRepo.findByVehicleNumberPlate(plate).orElse(null);
        VehicleOwnerContact row = existing == null ? new VehicleOwnerContact() : existing;
        if (existing == null) row.setVehicleNumberPlate(plate);
        row.setAddresses(addresses);
        row.setLastFetchedAt(new Date());
        writeRepo.save(row);
        log.info("contact cache refreshed for plate {} ({} address(es))", plate, addresses.size());
    }

    private static String extractPlate(String correlationId) {
        if (correlationId == null || !correlationId.startsWith(VehicleContactFetchBridge.CORR_PREFIX)) return null;
        String plate = correlationId.substring(VehicleContactFetchBridge.CORR_PREFIX.length());
        return plate.isBlank() ? null : plate;
    }

    private static JsonNode parseArray(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UtilSerializer.toJsonNode(UtilSerializer.fromJsonString(raw, Object.class));
        } catch (Exception ex) {
            return null;
        }
    }
}
