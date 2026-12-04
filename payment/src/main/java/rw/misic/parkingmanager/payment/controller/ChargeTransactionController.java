package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.payment.models.common.ChargeTransaction;
import rw.misic.parkingmanager.payment.service.common.ChargeTransactionService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;

import java.util.List;
import java.util.Map;

/**
 * Pass-through to the upstream recon feed so the mobile dashboard and operator tools can
 * see confirmed CASH + MoMo payments from the system of record. Scoped to the caller when
 * role 4, operator-selectable otherwise.
 */
@RestController
@RequestMapping("/api/v1/payment")
@Tag(name = "ChargeTransactions", description = "Upstream confirmed-payments feed (recon passthrough)")
public class ChargeTransactionController {

    private final ChargeTransactionService service;

    public ChargeTransactionController(ChargeTransactionService service) {
        this.service = service;
    }

    @Operation(summary = "List confirmed payments from upstream. Defaults to yesterday 00:00 → today 23:59:59. " +
            "Conductors (role 4) always see their own activity; other roles may pass userId.")
    @RequiresValidToken
    @GetMapping("/chargeTransactions")
    public ApiResponse<List<ChargeTransaction>> list(
            @RequestHeader Map<String, String> h,
            @RequestParam(value = "userId", required = false) String userId,
            @RequestParam(value = "startDateTime", required = false) String startDateTime,
            @RequestParam(value = "endDateTime", required = false) String endDateTime,
            HttpServletRequest http) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.list(sid, userId, startDateTime, endDateTime));
    }
}
