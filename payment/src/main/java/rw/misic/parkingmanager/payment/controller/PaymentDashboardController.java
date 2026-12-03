package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.payment.models.common.PaymentDashboardDto;
import rw.misic.parkingmanager.payment.service.common.PaymentDashboardService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;

import java.util.Map;

/**
 * Operator dashboard for today's payments. Conductors (role 4) see their own activity only;
 * other roles see the system-wide view. Scoping is enforced on the service side — this
 * controller just forwards the session id.
 */
@RestController
@RequestMapping("/api/v1/payment/dashboard")
@Tag(name = "PaymentDashboard", description = "Today's counts + sums by method and status")
public class PaymentDashboardController {

    private final PaymentDashboardService service;

    public PaymentDashboardController(PaymentDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Today's payment snapshot — scoped to caller when role 4, system-wide otherwise")
    @RequiresValidToken
    @GetMapping
    public ApiResponse<PaymentDashboardDto> today(@RequestHeader Map<String, String> h,
                                                  HttpServletRequest http) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.todayFor(sid));
    }
}
