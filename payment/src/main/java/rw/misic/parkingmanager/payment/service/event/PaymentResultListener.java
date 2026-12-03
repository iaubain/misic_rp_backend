package rw.misic.parkingmanager.payment.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentTransactionWriteRepository;
import rw.misic.parkingmanager.payment.service.common.PaymentInitiator;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;

import java.util.Optional;
import java.util.Set;

/**
 * Consumes {@code integration.call.result} events. If the {@code correlationId} matches one of
 * our open PaymentTransaction rows, applies the result and publishes
 * {@code payment.request.processed} via {@link PaymentResultPublisher}.
 */
@Component
public class PaymentResultListener implements DomainEventHandler<IntegrationCallResult> {

    private static final Logger log = LoggerFactory.getLogger(PaymentResultListener.class);

    private final PaymentTransactionWriteRepository txnRepo;
    private final PaymentInitiator initiator;
    private final PaymentResultPublisher publisher;

    public PaymentResultListener(PaymentTransactionWriteRepository txnRepo,
                                 PaymentInitiator initiator,
                                 PaymentResultPublisher publisher) {
        this.txnRepo = txnRepo;
        this.initiator = initiator;
        this.publisher = publisher;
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
        publisher.publish(updated, result.mappedResponse());
        log.info("payment {} → {} ({})", updated.getId(), updated.getStatus(),
                result.success() ? "ok" : result.errorCode());
    }
}
