package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.payment.models.common.PaymentDashboardDto;
import rw.misic.parkingmanager.payment.service.common.PaymentDashboardService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.Map;

/**
 * Operator dashboard. Default window is today (local tz); clients can pin a custom window
 * with {@code from} and/or {@code to} query params (both ISO-8601 dates, e.g. 2026-12-01).
 *
 * <p>Conductors (role 4) only see their own activity regardless of the window; higher roles
 * see system-wide stats.
 */
@RestController
@RequestMapping("/api/v1/payment/dashboard")
@Tag(name = "PaymentDashboard", description = "Counts + sums by method and status over a window")
public class PaymentDashboardController {

    private final PaymentDashboardService service;

    public PaymentDashboardController(PaymentDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Payment dashboard — today by default, or a custom [from, to] date range",
            description = "Both params are optional ISO-8601 dates (YYYY-MM-DD). " +
                    "`from` defaults to start-of-today; `to` defaults to no upper bound (now). " +
                    "Bounds are interpreted in the server's local timezone (Africa/Kigali).")
    @RequiresValidToken
    @GetMapping
    public ApiResponse<PaymentDashboardDto> dashboard(
            @RequestHeader Map<String, String> h,
            @Parameter(description = "Inclusive start, ISO date. Defaults to start-of-today if omitted.",
                    example = "2026-12-01")
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "Exclusive end, ISO date. Omit for 'up to now'.",
                    example = "2026-12-08")
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletRequest http
    ) {
        if (from != null && to != null && !to.isAfter(from)) {
            throw ApplicationException.badRequest("DASHBOARD_RANGE_INVALID",
                    "'to' must be strictly after 'from'");
        }
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.forRange(sid, startOfDay(from), startOfDay(to)));
    }

    /** Local-tz midnight at the given date, or null when the param was absent. */
    private static Date startOfDay(LocalDate date) {
        if (date == null) return null;
        return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
