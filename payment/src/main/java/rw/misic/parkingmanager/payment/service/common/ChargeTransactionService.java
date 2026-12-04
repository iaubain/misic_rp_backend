package rw.misic.parkingmanager.payment.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.payment.models.common.ChargeTransaction;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pass-through facade over the upstream {@code /payments/paymentTransactions} recon feed.
 * Conductor-scoped (role 4) callers always see their own activity; higher roles may pass
 * {@code userId} to inspect another operator.
 *
 * <p>Date window defaults to <b>start of yesterday → end of today</b>, matching the two-day
 * pagination the upstream service is built around.
 */
@Service
public class ChargeTransactionService {

    private static final Logger log = LoggerFactory.getLogger(ChargeTransactionService.class);
    private static final String TPL_RECON = "misic-payment-recon";
    private static final DateTimeFormatter UPSTREAM_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final IntegrationUtil integration;
    private final PaymentTransactionAccessGuard guard;

    public ChargeTransactionService(IntegrationUtil integration, PaymentTransactionAccessGuard guard) {
        this.integration = integration;
        this.guard = guard;
    }

    public List<ChargeTransaction> list(String sessionId, String requestedUserId,
                                        String startDateTime, String endDateTime) {
        SessionLite session = guard.requireSession(sessionId);

        // Role-4 scope: always force self. Higher roles may inspect any user id.
        String userId = guard.isConductor(session) ? session.userId()
                : (requestedUserId == null || requestedUserId.isBlank() ? session.userId() : requestedUserId);

        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        String start = (startDateTime == null || startDateTime.isBlank())
                ? today.minusDays(1).atStartOfDay().format(UPSTREAM_DATETIME)
                : startDateTime;
        String end   = (endDateTime == null || endDateTime.isBlank())
                ? today.atTime(23, 59, 59).format(UPSTREAM_DATETIME)
                : endDateTime;

        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("startDateTime",   start);
        ctx.put("endDateTime",     end);
        ctx.put("createdByUserId", userId);

        String corr = "charge-transactions:" + userId + ":" + System.nanoTime();
        IntegrationCallResult result = integration.invokeSync(TPL_RECON, ctx, corr);
        if (result == null || !result.success()) {
            String err = result == null ? "no response" : result.errorCode() + ": " + result.errorMessage();
            log.warn("charge transactions lookup for user {} failed: {}", userId, err);
            throw new ApplicationException(502, "CHARGE_TRANSACTIONS_UPSTREAM_ERROR",
                    result == null ? "upstream error" : err);
        }
        return parseList(result.responseBody());
    }

    private static List<ChargeTransaction> parseList(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) return List.of();
        try {
            JsonNode root = UtilSerializer.toJsonNode(UtilSerializer.fromJsonString(rawBody, Object.class));
            if (root == null || !root.isObject()) return List.of();
            JsonNode arr = root.path("paymentsTransactionsList");
            if (arr.isMissingNode() || arr.isNull() || !arr.isArray()) return List.of();
            List<ChargeTransaction> out = UtilSerializer.fromJsonNode(arr,
                    new tools.jackson.core.type.TypeReference<>() {});
            return out == null ? List.of() : out;
        } catch (Exception ex) {
            log.warn("failed to parse recon payload: {}", ex.getMessage());
            return List.of();
        }
    }

    /** Helper for callers that need now-in-upstream-format (not currently used but kept for symmetry). */
    public static String nowFormatted() {
        return LocalDateTime.now(ZoneId.systemDefault()).format(UPSTREAM_DATETIME);
    }
}
