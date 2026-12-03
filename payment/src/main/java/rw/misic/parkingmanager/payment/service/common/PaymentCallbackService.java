package rw.misic.parkingmanager.payment.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.payment.models.common.PaymentCallbackRequest;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentMethodReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentTransactionWriteRepository;
import rw.misic.parkingmanager.payment.service.event.PaymentResultPublisher;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;

import java.util.Date;

/**
 * Handles the generic {@code POST /payment/callback/{reference}} endpoint. Classifies
 * the {@code (statusCode, message)} payload via {@link CallbackClassifier} + the payment method's
 * {@code callback_mapping}, flips the transaction, and emits {@code payment.request.processed}.
 */
@Service
public class PaymentCallbackService {

    private static final Logger log = LoggerFactory.getLogger(PaymentCallbackService.class);

    private final PaymentTransactionWriteRepository txnRepo;
    private final PaymentMethodReadRepository methodRepo;
    private final PaymentResultPublisher publisher;

    public PaymentCallbackService(PaymentTransactionWriteRepository txnRepo,
                                  PaymentMethodReadRepository methodRepo,
                                  PaymentResultPublisher publisher) {
        this.txnRepo = txnRepo;
        this.methodRepo = methodRepo;
        this.publisher = publisher;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public PaymentTransaction apply(String reference, PaymentCallbackRequest req) {
        PaymentTransaction txn = txnRepo.findById(reference)
                .orElseThrow(() -> ResourceNotFoundException.of("PaymentTransaction", reference));

        // Idempotency — terminal state wins, no clobber.
        if (txn.getStatus() == PaymentStatus.SUCCESS || txn.getStatus() == PaymentStatus.FAILED) {
            log.info("callback ignored for {} — already {}", reference, txn.getStatus());
            return txn;
        }
        if (req == null || req.statusCode() == null) {
            throw ApplicationException.badRequest("CALLBACK_INVALID", "statusCode is required");
        }

        PaymentMethod method = methodRepo.findByName(txn.getMethodName()).orElse(null);
        CallbackClassifier.Decision decision = CallbackClassifier.classify(method, req.statusCode(), req.message());

        txn.setRespondedAt(new Date());
        txn.setRawResponse(req.message()); // the full callback body shape is just {statusCode, message}
        txn.setNextCheckStatusAt(null);     // callback trumps any outstanding check-status cycle
        if (decision.success()) {
            txn.setStatus(PaymentStatus.SUCCESS);
            txn.setErrorCode(null);
            txn.setErrorMessage(null);
        } else {
            txn.setStatus(PaymentStatus.FAILED);
            txn.setErrorCode(decision.code());
            txn.setErrorMessage(decision.message() != null ? decision.message() : req.message());
        }
        PaymentTransaction saved = txnRepo.save(txn);
        publisher.publish(saved);
        log.info("callback applied: {} → {} ({})", reference, saved.getStatus(), decision.code());
        return saved;
    }
}
