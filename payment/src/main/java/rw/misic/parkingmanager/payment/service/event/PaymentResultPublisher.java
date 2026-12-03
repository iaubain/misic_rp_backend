package rw.misic.parkingmanager.payment.service.event;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment_util.PaymentRequested;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventPublisher;

import java.util.Map;

/**
 * Centralizes emission of {@code DomainEvent<PaymentRequested>} so the initiator, the callback
 * handler, and the status-check scheduler all publish an identical shape.
 */
@Component
public class PaymentResultPublisher {

    private static final String EVENT_TYPE = "payment.request.processed";
    private static final String SOURCE = "payment";

    private final DomainEventPublisher events;

    public PaymentResultPublisher(DomainEventPublisher events) {
        this.events = events;
    }

    public void publish(PaymentTransaction txn) {
        publish(txn, Map.of());
    }

    public void publish(PaymentTransaction txn, Map<String, Object> mappedResponse) {
        events.publish(DomainEvent.of(EVENT_TYPE, SOURCE, txn.getId(), new PaymentRequested(
                txn.getId(),
                txn.getMethodName(),
                txn.getKind().name(),
                txn.getAmount(),
                txn.getDestinationRef(),
                txn.getUserId(),
                txn.getStatus().name(),
                txn.getUpstreamRef(),
                txn.getErrorCode(),
                txn.getErrorMessage(),
                mappedResponse
        )));
    }
}
