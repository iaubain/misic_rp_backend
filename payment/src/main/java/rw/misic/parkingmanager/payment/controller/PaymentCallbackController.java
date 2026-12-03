package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import rw.misic.parkingmanager.payment.models.common.PaymentCallbackRequest;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.service.common.PaymentCallbackService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;

import java.util.Map;

/**
 * Generic callback endpoint for upstream payment providers. Takes the reference (our transaction
 * id) as a path variable and a {@code {statusCode, message}} body; classifies via the payment
 * method's {@code callbackMapping}, flips the transaction, and emits {@code payment.request.processed}.
 *
 * <p>Deliberately NOT guarded by {@code @RequiresValidToken} — upstream providers call this
 * with their own auth (if any). Lock it down via firewall / shared secret header when real
 * providers get wired.
 */
@RestController
@RequestMapping("/api/v1/payment/callback")
@Tag(name = "PaymentCallback", description = "Generic upstream callback webhook — {statusCode, message} → classified by payment_method.callbackMapping")
public class PaymentCallbackController {

    private final PaymentCallbackService service;

    public PaymentCallbackController(PaymentCallbackService service) { this.service = service; }

    @Operation(summary = "Apply an upstream callback for a given payment reference")
    @PostMapping("/{reference}")
    public ApiResponse<PaymentTransaction> apply(
            @RequestHeader Map<String, String> h,
            @Parameter(description = "Payment transaction id") @PathVariable String reference,
            @Valid @RequestBody PaymentCallbackRequest body) {
        return ApiResponse.ok(service.apply(reference, body));
    }
}
