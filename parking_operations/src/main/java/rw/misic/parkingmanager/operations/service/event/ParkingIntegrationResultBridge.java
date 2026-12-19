package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.service.loader.ParkingIntegrationTemplatesSeeder;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;
import rw.misic.parkingmanager.utilities.event.DomainEventPublisher;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Set;

/**
 * Translates generic {@code integration.call.result} events (templateName ==
 * {@code misic-get-vehicle-debt} / {@code misic-record-parking-billing}) into the parking-
 * specific domain events {@code parking.ops.balance} and {@code parking.ops.billing}.
 *
 * <p>Other modules (notifications, analytics) can subscribe to the parking.* types without
 * having to know about the integration template namespace or how correlationIds are stamped.
 */
@Component
public class ParkingIntegrationResultBridge implements DomainEventHandler<IntegrationCallResult> {

    private static final Logger log = LoggerFactory.getLogger(ParkingIntegrationResultBridge.class);
    private static final String SOURCE            = "parking_operations";
    private static final String TYPE_BALANCE      = "parking.ops.balance";
    private static final String TYPE_BILLING      = "parking.ops.billing";
    private static final String TYPE_SUBSCRIPTION = "parking.ops.subscription";

    private final ParkingLogReadRepository readRepo;
    private final DomainEventPublisher events;

    public ParkingIntegrationResultBridge(ParkingLogReadRepository readRepo,
                                          DomainEventPublisher events) {
        this.readRepo = readRepo;
        this.events = events;
    }

    @Override public Set<String> acceptedTypes() { return Set.of("integration.call.result"); }
    @Override public Class<IntegrationCallResult> payloadType() { return IntegrationCallResult.class; }

    @Override
    public void handle(DomainEvent<IntegrationCallResult> event) {
        IntegrationCallResult r = event.data();
        if (r == null || r.templateName() == null || r.correlationId() == null) return;

        if (Objects.equals(r.templateName(), ParkingIntegrationTemplatesSeeder.TPL_GET_DEBT)) {
            emitBalance(r);
        } else if (Objects.equals(r.templateName(), ParkingIntegrationTemplatesSeeder.TPL_RECORD_BILLING)) {
            emitBilling(r);
        } else if (Objects.equals(r.templateName(), ParkingIntegrationTemplatesSeeder.TPL_SUBSCRIPTION_INQUIRY)) {
            emitSubscription(r);
        }
        // other templates are not ours — ignore
    }

    private void emitSubscription(IntegrationCallResult r) {
        ParkingLog pl = readRepo.findById(r.correlationId()).orElse(null);
        if (pl == null) {
            log.debug("subscription result {} — correlationId not a parking log, ignoring",
                    r.correlationId());
            return;
        }
        JsonNode body = r.success() ? parseJsonBody(r.responseBody()) : null;
        ParkingSubscriptionFetchedEvent payload = new ParkingSubscriptionFetchedEvent(
                pl.getId(), pl.getVehicleNumberPlate(),
                body, r.success(), r.errorCode(), r.errorMessage());
        events.publish(DomainEvent.of(TYPE_SUBSCRIPTION, SOURCE, pl.getId(), payload));
    }

    private static JsonNode parseJsonBody(String body) {
        if (body == null || body.isBlank()) return null;
        try {
            return UtilSerializer.toJsonNode(UtilSerializer.fromJsonString(body, Object.class));
        } catch (Exception ex) {
            return null;
        }
    }

    private void emitBalance(IntegrationCallResult r) {
        ParkingLog pl = readRepo.findById(r.correlationId()).orElse(null);
        if (pl == null) {
            log.debug("balance result {} — correlationId not a parking log, ignoring", r.correlationId());
            return;
        }
        BigDecimal balance = null;
        if (r.success()) {
            balance = parseBalance(r.responseBody());
            if (balance == null) {
                log.warn("balance result for {} succeeded but body '{}' is not numeric", pl.getId(), r.responseBody());
            }
        }
        ParkingBalanceFetchedEvent payload = new ParkingBalanceFetchedEvent(
                pl.getId(), pl.getVehicleNumberPlate(),
                balance, r.success(), r.errorCode(), r.errorMessage());
        events.publish(DomainEvent.of(TYPE_BALANCE, SOURCE, pl.getId(), payload));
    }

    private void emitBilling(IntegrationCallResult r) {
        ParkingLog pl = readRepo.findById(r.correlationId()).orElse(null);
        if (pl == null) {
            log.debug("billing result {} — correlationId not a parking log, ignoring", r.correlationId());
            return;
        }
        String upstreamCode = r.mappedResponse() == null ? null
                : str(r.mappedResponse().get("upstreamCode"));
        String message = r.mappedResponse() == null ? null
                : str(r.mappedResponse().get("message"));
        ParkingBillingRecordedEvent payload = new ParkingBillingRecordedEvent(
                pl.getId(), pl.getVehicleNumberPlate(),
                r.success(), upstreamCode, message, r.errorCode(), r.errorMessage());
        events.publish(DomainEvent.of(TYPE_BILLING, SOURCE, pl.getId(), payload));
    }

    /**
     * Upstream debt response is a raw text like {@code "-1320.0"} (negative = debt owed,
     * positive = credit / savings the vehicle has with the parking system). We preserve the
     * sign so downstream consumers — specifically {@code payableAmount} computation on
     * park-out and the pre-payment guard in {@code PaymentInitiator} — know which side of
     * zero the vehicle is on.
     */
    private static BigDecimal parseBalance(String body) {
        if (body == null || body.isBlank()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(body.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
