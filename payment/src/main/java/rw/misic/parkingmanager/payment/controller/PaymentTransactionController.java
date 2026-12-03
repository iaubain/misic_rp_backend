package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.payment.models.common.InitiatePaymentRequest;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentTransactionReadRepository;
import rw.misic.parkingmanager.payment.service.common.PaymentInitiator;
import rw.misic.parkingmanager.payment.service.common.PaymentTransactionAccessGuard;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payment/transaction")
@Tag(name = "PaymentTransaction", description = "Initiate + read payment transactions")
public class PaymentTransactionController {

    private final PaymentInitiator initiator;
    private final PaymentTransactionReadRepository readRepo;
    private final PaymentTransactionAccessGuard guard;

    public PaymentTransactionController(PaymentInitiator initiator,
                                        PaymentTransactionReadRepository readRepo,
                                        PaymentTransactionAccessGuard guard) {
        this.initiator = initiator;
        this.readRepo = readRepo;
        this.guard = guard;
    }

    @Operation(summary = "Initiate a payment — validates the form against the method's form_config, " +
            "resolves placeholders, and dispatches to the integration template (async by default).")
    @RequiresValidToken
    @PostMapping
    public ApiResponse<PaymentTransaction> initiate(@RequestHeader Map<String, String> h,
                                                    @Valid @RequestBody InitiatePaymentRequest req,
                                                    HttpServletRequest http) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(initiator.initiate(req, sid));
    }

    @Operation(summary = "Get a transaction by id — conductors (role 4) may only read rows they initiated")
    @RequiresValidToken
    @GetMapping("/{id}")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ApiResponse<PaymentTransaction> getById(@RequestHeader Map<String, String> h,
                                                   @PathVariable String id,
                                                   HttpServletRequest http) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        SessionLite session = guard.requireSession(sid);
        PaymentTransaction txn = readRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("PaymentTransaction", id));
        guard.requireVisible(txn, session);
        return ApiResponse.ok(txn);
    }

    @Operation(summary = "Filter today's transactions. Conductors (role 4) see only their own; " +
            "other roles see all. Window is {@code createdDate >= start-of-today} and can't be widened.")
    @RequiresValidToken
    @PostMapping("/filter")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ApiResponse<PageResponse<PaymentTransaction>> filter(@RequestHeader Map<String, String> h,
                                                                @RequestBody(required = false) FilterRequest f,
                                                                HttpServletRequest http) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        SessionLite session = guard.requireSession(sid);
        return ApiResponse.ok(readRepo.filter(guard.today(f, session)));
    }

    @Operation(summary = "Archive filter — same shape as /filter but for transactions older than today. " +
            "Conductors still see only their own rows.")
    @RequiresValidToken
    @PostMapping("/archive/filter")
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public ApiResponse<PageResponse<PaymentTransaction>> archiveFilter(@RequestHeader Map<String, String> h,
                                                                       @RequestBody(required = false) FilterRequest f,
                                                                       HttpServletRequest http) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        SessionLite session = guard.requireSession(sid);
        return ApiResponse.ok(readRepo.filter(guard.archive(f, session)));
    }
}
