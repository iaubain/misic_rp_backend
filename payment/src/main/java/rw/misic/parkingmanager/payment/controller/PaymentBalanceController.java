package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.payment.models.common.BalanceCheckResponse;
import rw.misic.parkingmanager.payment.models.common.BalanceCheckType;
import rw.misic.parkingmanager.payment.service.common.BalanceCheckService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.util.Locale;
import java.util.Map;

/**
 * Sync balance lookup for field workers. Pluggable by {@code type} — today only {@code vehicle},
 * future types (bank account, wallet, aggregator) layer in on the service side without
 * changing the API shape.
 */
@RestController
@RequestMapping("/api/v1/payment")
@Tag(name = "BalanceCheck", description = "Sync balance lookup across pluggable account types")
public class PaymentBalanceController {

    private final BalanceCheckService service;

    public PaymentBalanceController(BalanceCheckService service) {
        this.service = service;
    }

    @Operation(summary = "Lookup balance for an account (currently: VEHICLE plate → parking debt)")
    @RequiresValidToken
    @GetMapping("/checkBalance")
    public ApiResponse<BalanceCheckResponse> check(@RequestHeader Map<String, String> h,
                                                   @RequestParam("type") String type,
                                                   @RequestParam("account") String account) {
        BalanceCheckType resolved;
        try {
            resolved = BalanceCheckType.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw ApplicationException.badRequest("CHECK_BALANCE_TYPE_UNKNOWN",
                    "unknown balance type '" + type + "' — allowed: vehicle");
        }
        return ApiResponse.ok(service.check(resolved, account));
    }
}
