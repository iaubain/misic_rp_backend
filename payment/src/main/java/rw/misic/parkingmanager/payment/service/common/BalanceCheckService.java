package rw.misic.parkingmanager.payment.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.payment.models.common.BalanceCheckResponse;
import rw.misic.parkingmanager.payment.models.common.BalanceCheckType;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.math.BigDecimal;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sync balance lookup across the pluggable set of {@link BalanceCheckType}s. Today only
 * VEHICLE is wired (plate → parking debt via {@code misic-get-vehicle-debt}); new types
 * join by extending the switch and seeding their integration template.
 *
 * <p>Deliberately NOT a general CRUD-style service — balance queries are read-through to
 * upstream every time (no caching). If latency becomes a concern we can layer a short TTL
 * cache keyed on (type, account) later.
 */
@Service
public class BalanceCheckService {

    private static final Logger log = LoggerFactory.getLogger(BalanceCheckService.class);
    private static final String TPL_VEHICLE_DEBT = "misic-get-vehicle-debt";

    private final IntegrationUtil integration;

    public BalanceCheckService(IntegrationUtil integration) {
        this.integration = integration;
    }

    public BalanceCheckResponse check(BalanceCheckType type, String account) {
        if (account == null || account.isBlank()) {
            throw ApplicationException.badRequest("CHECK_BALANCE_ACCOUNT_REQUIRED",
                    "account query parameter is required");
        }
        return switch (type) {
            case VEHICLE -> checkVehicle(account.trim().toUpperCase());
        };
    }

    private BalanceCheckResponse checkVehicle(String plate) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("plateNumber", plate);

        String correlationId = "balance-check:vehicle:" + plate + ":" + System.nanoTime();
        IntegrationCallResult result = integration.invokeSync(TPL_VEHICLE_DEBT, ctx, correlationId);
        if (result == null) {
            throw ApplicationException.conflict("BALANCE_CHECK_FAILED",
                    "no response from upstream debt service");
        }
        if (!result.success()) {
            log.warn("vehicle balance lookup {} failed: {} {}", plate, result.errorCode(), result.errorMessage());
            throw new ApplicationException(502, "BALANCE_CHECK_UPSTREAM_ERROR",
                    result.errorCode() == null ? "upstream failure" : result.errorCode());
        }
        return new BalanceCheckResponse(
                BalanceCheckType.VEHICLE, plate,
                parseBalance(result.responseBody()),
                new Date(),
                result.responseBody());
    }

    /**
     * Upstream debt response is a bare numeric string (e.g. {@code "-1320.0"}) — negative
     * means debt owed. Store/return the absolute amount; non-numeric responses degrade to
     * zero so the API never 500s on an upstream quirk.
     */
    static BigDecimal parseBalance(String body) {
        if (body == null || body.isBlank()) return BigDecimal.ZERO;
        try {
            BigDecimal raw = new BigDecimal(body.trim());
            return raw.signum() < 0 ? raw.abs() : BigDecimal.ZERO;
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }
}
