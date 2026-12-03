package rw.misic.parkingmanager.payment.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentTransactionWriteRepository;
import rw.misic.parkingmanager.payment.service.common.PaymentInitiator;
import rw.misic.parkingmanager.payment_util.PaymentRequested;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;
import rw.misic.parkingmanager.utilities.event.DomainEventPublisher;

import java.util.Optional;
import java.util.Set;

/**
 * Consumes {@code integration.call.result} events. If the {@code correlationId} matches one of
 * our open PaymentTransaction rows, we apply the result and publish {@code payment.request.processed}
 * so other modules (notification, analytics) can react.
 */
@Component
public class PaymentResultListener implements DomainEventHandler<IntegrationCallResult> {

    private static final Logger log = LoggerFactory.getLogger(PaymentResultListener.class);
    private static final String EVENT_TYPE = "payment.request.processed";
    private static final String SOURCE = "payment";

    private final PaymentTransactionWriteRepository txnRepo;
    private final PaymentInitiator initiator;
    private final DomainEventPublisher events;

    public PaymentResultListener(PaymentTransactionWriteRepository txnRepo,
                                 PaymentInitiator initiator,
                                 DomainEventPublisher events) {
        this.txnRepo = txnRepo;
        this.initiator = initiator;
        this.events = events;
    }

    @Override
    public Set<String> acceptedTypes() { return Set.of("integration.call.result"); }

    @Override
    public Class<IntegrationCallResult> payloadType() { return IntegrationCallResult.class; }

    @Override
    public void handle(DomainEvent<IntegrationCallResult> event) {
        IntegrationCallResult result = event.data();
        if (result == null || result.correlationId() == null) return;

        Optional<PaymentTransaction> maybe = txnRepo.findById(result.correlationId());
        if (maybe.isEmpty()) {
            log.debug("integration.call.result for {} — not a payment txn, ignoring", result.correlationId());
            return;
        }
        PaymentTransaction updated = initiator.applyResult(maybe.get(), result);
        events.publish(DomainEvent.of(EVENT_TYPE, SOURCE, updated.getId(), new PaymentRequested(
                updated.getId(),
                updated.getMethodName(),
                updated.getKind().name(),
                updated.getAmount(),
                updated.getDestinationRef(),
                updated.getUserId(),
                updated.getStatus().name(),
                updated.getUpstreamRef(),
                updated.getErrorCode(),
                updated.getErrorMessage(),
                result.mappedResponse()
        )));
        log.info("payment {} → {} ({})", updated.getId(), updated.getStatus(),
                result.success() ? "ok" : result.errorCode());
    }
}
