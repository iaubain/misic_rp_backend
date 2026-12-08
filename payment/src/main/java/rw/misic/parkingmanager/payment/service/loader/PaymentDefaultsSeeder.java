package rw.misic.parkingmanager.payment.service.loader;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.integrations.repository.read.parking_manager.IntegrationTemplateReadRepository;
import rw.misic.parkingmanager.integrations.repository.write.parking_manager.IntegrationTemplateWriteRepository;
import rw.misic.parkingmanager.payment.models.common.PaymentKind;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentMethodReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentMethodWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Seeds the canonical integration templates + payment methods for the MVP flows:
 * CASH (manualPayment/create), MTN MoMo and Airtel Money (initiatePaymentRequest/).
 *
 * <p>Idempotent on name — existing rows are not touched. Soft-deleted rows are revived via
 * native UPDATE (same pattern as {@code NotificationTemplateSeeder}).
 */
@Component
public class PaymentDefaultsSeeder {

    private static final Logger log = LoggerFactory.getLogger(PaymentDefaultsSeeder.class);

    public static final String TPL_MANUAL       = "misic-manual-payment";
    public static final String TPL_MOMO         = "misic-momo-initiate-payment";
    public static final String TPL_RECON        = "misic-payment-recon";
    public static final String TPL_CHECK_STATUS = "misic-payment-check-status";

    private static final String URL_PAYMENT_TRANSACTIONS =
            "http://misichost1.galaxygroup.biz/KVCSPaymentsManagerV3/payments/paymentTransactions";

    public static final String METHOD_CASH   = "CASH_FIELD";
    public static final String METHOD_MTN    = "MOMO_MTN";
    public static final String METHOD_AIRTEL = "MOMO_AIRTEL";

    public static final String PAYMENT_SP_ID_MTN    = "2484";
    public static final String PAYMENT_SP_ID_AIRTEL = "3382";

    /* ---- Icons: simple inline SVGs, base64-encoded as data URIs for inline <img src=…> use. ---- */

    private static final String ICON_CASH = dataUri(
            "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64' width='64' height='64'>" +
            "<rect width='64' height='64' rx='12' fill='#2e7d32'/>" +
            "<text x='50%' y='57%' text-anchor='middle' fill='#ffffff' " +
            "font-family='sans-serif' font-size='18' font-weight='700'>RWF</text>" +
            "</svg>");

    private static final String ICON_MTN = dataUri(
            "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64' width='64' height='64'>" +
            "<circle cx='32' cy='32' r='30' fill='#ffcb05'/>" +
            "<text x='50%' y='58%' text-anchor='middle' fill='#0033a0' " +
            "font-family='sans-serif' font-size='18' font-weight='800'>MTN</text>" +
            "</svg>");

    private static final String ICON_AIRTEL = dataUri(
            "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64' width='64' height='64'>" +
            "<rect width='64' height='64' rx='12' fill='#e4002b'/>" +
            "<text x='50%' y='58%' text-anchor='middle' fill='#ffffff' " +
            "font-family='sans-serif' font-size='14' font-weight='700'>airtel</text>" +
            "</svg>");

    private static String dataUri(String svg) {
        return "data:image/svg+xml;base64," +
                Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
    }

    private final IntegrationTemplateReadRepository templateReadRepo;
    private final IntegrationTemplateWriteRepository templateWriteRepo;
    private final PaymentMethodReadRepository methodReadRepo;
    private final PaymentMethodWriteRepository methodWriteRepo;
    private final JdbcTemplate jdbc;

    public PaymentDefaultsSeeder(IntegrationTemplateReadRepository templateReadRepo,
                                 IntegrationTemplateWriteRepository templateWriteRepo,
                                 PaymentMethodReadRepository methodReadRepo,
                                 PaymentMethodWriteRepository methodWriteRepo,
                                 @Qualifier("parkingManagerWriteDataSource") DataSource ds) {
        this.templateReadRepo = templateReadRepo;
        this.templateWriteRepo = templateWriteRepo;
        this.methodReadRepo = methodReadRepo;
        this.methodWriteRepo = methodWriteRepo;
        this.jdbc = new JdbcTemplate(ds);
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seed() {
        seedTemplateManual();
        seedTemplateMomo();
        seedTemplateRecon();
        seedTemplateCheckStatus();
        refreshManualPaymentContract();
        seedMethodCash();
        seedMethodMtn();
        seedMethodAirtel();
        refreshCashFormConfig();
        refreshMomoFormConfigs();
        refreshMomoCheckStatusWiring();
        refreshMomoSuccessCriteria();
    }

    /* --------- recon + check-status templates (both hit /payments/paymentTransactions) --------- */

    /**
     * Reconciliation feed: returns every confirmed payment for a user in a date window —
     * CASH + MoMo in a single list. The future {@code PaymentReconciliationScheduler} will
     * use this to cross-check our PENDING_UPSTREAM rows against upstream ground truth and
     * flip stragglers to SUCCESS when they appear here.
     */
    private void seedTemplateRecon() {
        if (templateReadRepo.findByName(TPL_RECON).isPresent()) return;
        if (reviveTemplateIfSoftDeleted(TPL_RECON, URL_PAYMENT_TRANSACTIONS,
                reconHeaders(), reconBody(), reconSuccess(), reconRetry(), null, null, 30_000L)) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_RECON);
        t.setMethod("POST");
        t.setUrlTemplate(URL_PAYMENT_TRANSACTIONS);
        t.setHeaders(UtilSerializer.toJsonNode(reconHeaders()));
        t.setBodyContentType("application/json");
        t.setBodyTemplate(UtilSerializer.toJsonNode(reconBody()));
        t.setTimeoutMs(30_000L);
        t.setRetry(UtilSerializer.toJsonNode(reconRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(reconSuccess()));
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_RECON);
    }

    private static Object reconHeaders() {
        return linked(Map.entry("Content-Type", "application/json"));
    }

    private static Object reconBody() {
        return linked(
                Map.entry("startDateTime",   "${startDateTime}"),
                Map.entry("endDateTime",     "${endDateTime}"),
                Map.entry("createdByUserId", "${createdByUserId}")
        );
    }

    /** HTTP 200 is enough — an empty list is a legitimate "no payments in this window" answer. */
    private static Object reconSuccess() {
        return linked(Map.entry("expectedStatus", List.of(200)));
    }

    private static Object reconRetry() {
        return linked(
                Map.entry("maxAttempts", 3),
                Map.entry("initialBackoffMs", 1_000),
                Map.entry("backoffMultiplier", 2.0),
                Map.entry("maxBackoffMs", 10_000),
                Map.entry("retryableStatusCodes", List.of(500, 502, 503, 504, 408, 429)),
                Map.entry("retryOnIoError", true)
        );
    }

    /**
     * Per-transaction check-status: same endpoint, filtered by our {@code paymentRef}. Seeded
     * disabled by default — enable + attach to {@code MOMO_MTN}/{@code MOMO_AIRTEL} via
     * {@code PaymentMethod.checkStatusTemplate} once upstream confirms they honour our paymentRef
     * across all channels. Body carries the same date window as recon so callers can scope
     * the search within today / the last N hours.
     */
    private void seedTemplateCheckStatus() {
        if (templateReadRepo.findByName(TPL_CHECK_STATUS).isPresent()) return;
        if (reviveTemplateIfSoftDeletedDisabled(TPL_CHECK_STATUS, URL_PAYMENT_TRANSACTIONS,
                reconHeaders(), checkStatusBody(), reconSuccess(), reconRetry(), null, null, 30_000L)) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_CHECK_STATUS);
        t.setMethod("POST");
        t.setUrlTemplate(URL_PAYMENT_TRANSACTIONS);
        t.setHeaders(UtilSerializer.toJsonNode(reconHeaders()));
        t.setBodyContentType("application/json");
        t.setBodyTemplate(UtilSerializer.toJsonNode(checkStatusBody()));
        t.setTimeoutMs(30_000L);
        t.setRetry(UtilSerializer.toJsonNode(reconRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(reconSuccess()));
        t.setEnabled(false); // activated when the per-txn check-status flow is wired
        templateWriteRepo.save(t);
        log.info("seeded integration template {} (disabled)", TPL_CHECK_STATUS);
    }

    private static Object checkStatusBody() {
        return linked(
                Map.entry("startDateTime", "${startDateTime}"),
                Map.entry("endDateTime",   "${endDateTime}"),
                Map.entry("paymentRef",    "${paymentRef}")
        );
    }

    /** Variant of {@link #reviveTemplateIfSoftDeleted} that restores the row as disabled. */
    private boolean reviveTemplateIfSoftDeletedDisabled(String name, String url, Object headers, Object body,
                                                        Object success, Object retry, Object responseMap,
                                                        Object errMap, long timeoutMs) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM integration_templates WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, name);
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE integration_templates SET deleted_at = NULL, enabled = FALSE, " +
                        "url_template = ?, headers = ?, body_template = ?, success_criteria = ?, retry = ?, " +
                        "response_mapping = ?, error_mapping = ?, timeout_ms = ?, updated_date = NOW() WHERE name = ?",
                url, UtilSerializer.toJsonString(headers), UtilSerializer.toJsonString(body),
                UtilSerializer.toJsonString(success), UtilSerializer.toJsonString(retry),
                responseMap == null ? null : UtilSerializer.toJsonString(responseMap),
                errMap == null ? null : UtilSerializer.toJsonString(errMap),
                timeoutMs, name);
        log.info("revived soft-deleted integration template {} (left disabled)", name);
        return true;
    }

    /**
     * Earlier seeds set CASH paymentDate/savedDate to generator NOW_ISO which emits ISO-8601
     * with microseconds; KVCS manual-payment refuses that (code 105 — bad date format).
     * Also overrides the correlation convention (id/paymentRef) on older rows so they pick up
     * the parking-log-aware mapping. Idempotent.
     */
    private void refreshCashFormConfig() {
        jdbc.update(
                "UPDATE payment_methods SET form_config = ?, updated_date = NOW() " +
                        "WHERE name = ? AND deleted_at IS NULL",
                UtilSerializer.toJsonString(cashFormConfig()), METHOD_CASH);
    }

    /**
     * Refresh MOMO method form_configs so existing rows pick up the new correlation convention
     * (destChargeId = FORM_OR_AUTO on parkingLogId; paymentRef = TXN_ID). Also keeps the
     * paymentSPId STATIC matching the current constants in case operators rotated them.
     */
    private void refreshMomoFormConfigs() {
        jdbc.update(
                "UPDATE payment_methods SET form_config = ?, updated_date = NOW() " +
                        "WHERE name = ? AND deleted_at IS NULL",
                UtilSerializer.toJsonString(momoFormConfig(PAYMENT_SP_ID_MTN)), METHOD_MTN);
        jdbc.update(
                "UPDATE payment_methods SET form_config = ?, updated_date = NOW() " +
                        "WHERE name = ? AND deleted_at IS NULL",
                UtilSerializer.toJsonString(momoFormConfig(PAYMENT_SP_ID_AIRTEL)), METHOD_AIRTEL);
    }

    /**
     * Point {@code MOMO_MTN} and {@code MOMO_AIRTEL} at the shared check-status template +
     * carry its retry knobs. Template itself ships disabled; the scheduler short-circuits on
     * disabled templates so wiring the method side early is safe. When ops are ready to run
     * the status loop, flip {@code integration_templates.enabled=TRUE} on {@code misic-payment-check-status}.
     */
    private void refreshMomoCheckStatusWiring() {
        String cfg = UtilSerializer.toJsonString(linked(
                Map.entry("maxRetries",        12),
                Map.entry("initialWaitMs",     30_000L),
                Map.entry("backoffMultiplier", 1.5),
                Map.entry("maxWaitMs",         300_000L)));
        for (String methodName : new String[]{METHOD_MTN, METHOD_AIRTEL}) {
            jdbc.update(
                    "UPDATE payment_methods SET check_status_template = ?, check_status_config = ?, " +
                            "updated_date = NOW() WHERE name = ? AND deleted_at IS NULL",
                    TPL_CHECK_STATUS, cfg, methodName);
        }
    }

    /**
     * Re-apply the MOMO template's success + error mappings so already-seeded boxes converge
     * on the current contract without a manual SQL patch. Idempotent.
     *
     * <p>History: an earlier revision added 307 to the success whitelist as a pending state;
     * the upstream team then clarified 307 is a terminal failure. Keeping this migration in
     * place ensures boxes that ran the intermediate version roll back to {"200","301"} + get
     * the 307 error row.
     */
    private void refreshMomoSuccessCriteria() {
        jdbc.update(
                "UPDATE integration_templates SET success_criteria = ?, error_mapping = ?, " +
                        "updated_date = NOW() WHERE name = ? AND deleted_at IS NULL",
                UtilSerializer.toJsonString(momoSuccess()),
                UtilSerializer.toJsonString(momoErrorMapping()),
                TPL_MOMO);
    }

    /**
     * Re-apply success / response / error mapping on the manual-payment template. The upstream
     * envelope wraps the payload under {@code manualPaymentDisplayDetails} and signals
     * success via {@code status.code == "100"}; earlier seeds treated any HTTP 200 as success,
     * which caused bad-request responses (status.code=105) to land as SUCCESS. Idempotent.
     */
    private void refreshManualPaymentContract() {
        jdbc.update(
                "UPDATE integration_templates SET success_criteria = ?, response_mapping = ?, " +
                        "error_mapping = ?, updated_date = NOW() WHERE name = ? AND deleted_at IS NULL",
                UtilSerializer.toJsonString(manualSuccess()),
                UtilSerializer.toJsonString(manualResponseMapping()),
                UtilSerializer.toJsonString(manualErrorMapping()),
                TPL_MANUAL);
    }

    /* --------- integration templates --------- */

    private void seedTemplateManual() {
        if (templateReadRepo.findByName(TPL_MANUAL).isPresent()) return;
        if (reviveTemplateIfSoftDeleted(TPL_MANUAL,
                "http://misichost1.galaxygroup.biz:20109/KVCSPaymentsManager/payments/manualPayment/create",
                manualHeaders(), manualBody(), manualSuccess(), manualRetry(), manualResponseMapping(),
                manualErrorMapping(), 20_000L)) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_MANUAL);
        t.setMethod("POST");
        t.setUrlTemplate("http://misichost1.galaxygroup.biz:20109/KVCSPaymentsManager/payments/manualPayment/create");
        t.setHeaders(UtilSerializer.toJsonNode(manualHeaders()));
        t.setBodyContentType("application/json");
        t.setBodyTemplate(UtilSerializer.toJsonNode(manualBody()));
        t.setTimeoutMs(20_000L);
        t.setRetry(UtilSerializer.toJsonNode(manualRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(manualSuccess()));
        t.setResponseMapping(UtilSerializer.toJsonNode(manualResponseMapping()));
        t.setErrorMapping(UtilSerializer.toJsonNode(manualErrorMapping()));
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_MANUAL);
    }

    private void seedTemplateMomo() {
        if (templateReadRepo.findByName(TPL_MOMO).isPresent()) return;
        if (reviveTemplateIfSoftDeleted(TPL_MOMO,
                "http://misichost1.galaxygroup.biz/KVCSPaymentsManagerV3/payments/initiatePaymentRequest/",
                momoHeaders(), momoBody(), momoSuccess(), momoRetry(), momoResponseMapping(),
                momoErrorMapping(), 30_000L)) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_MOMO);
        t.setMethod("POST");
        t.setUrlTemplate("http://misichost1.galaxygroup.biz/KVCSPaymentsManagerV3/payments/initiatePaymentRequest/");
        t.setHeaders(UtilSerializer.toJsonNode(momoHeaders()));
        t.setBodyContentType("application/json");
        t.setBodyTemplate(UtilSerializer.toJsonNode(momoBody()));
        t.setTimeoutMs(30_000L);
        t.setRetry(UtilSerializer.toJsonNode(momoRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(momoSuccess()));
        t.setResponseMapping(UtilSerializer.toJsonNode(momoResponseMapping()));
        t.setErrorMapping(UtilSerializer.toJsonNode(momoErrorMapping()));
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_MOMO);
    }

    private boolean reviveTemplateIfSoftDeleted(String name, String url, Object headers, Object body,
                                                Object success, Object retry, Object responseMap,
                                                Object errMap, long timeoutMs) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM integration_templates WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, name);
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE integration_templates SET deleted_at = NULL, enabled = TRUE, " +
                        "url_template = ?, headers = ?, body_template = ?, success_criteria = ?, retry = ?, " +
                        "response_mapping = ?, error_mapping = ?, timeout_ms = ?, updated_date = NOW() WHERE name = ?",
                url, UtilSerializer.toJsonString(headers), UtilSerializer.toJsonString(body),
                UtilSerializer.toJsonString(success), UtilSerializer.toJsonString(retry),
                UtilSerializer.toJsonString(responseMap), UtilSerializer.toJsonString(errMap),
                timeoutMs, name);
        log.info("revived soft-deleted integration template {}", name);
        return true;
    }

    private static Object manualHeaders() {
        return linked(Map.entry("Content-Type", "application/json"));
    }

    private static Object manualBody() {
        return linked(
                Map.entry("id",              "${id}"),
                Map.entry("amount",          "${amount}"),
                Map.entry("paymentDate",     "${paymentDate}"),
                Map.entry("paymentRef",      "${paymentRef}"),
                Map.entry("paymentRefType",  0),
                Map.entry("paymentMode",     1468),
                Map.entry("dest_plate_num",  "${dest_plate_num}"),
                Map.entry("paid_by",         "${paid_by}"),
                Map.entry("savedBy",         "${savedBy}"),
                Map.entry("savedByName",     "${savedByName}"),
                Map.entry("savedByUserName", "${savedByUserName}"),
                Map.entry("savedByUserId",   "${savedByUserId}"),
                Map.entry("savedDate",       "${savedDate}")
        );
    }

    private static Object manualSuccess() {
        // HTTP 200 AND upstream envelope's status.code == "100" (upstream also returns 105 etc.
        // on bad input while still answering 200 OK).
        return linked(
                Map.entry("expectedStatus", List.of(200)),
                Map.entry("bodyConditions", List.of(
                        linked(Map.entry("path", "$.status.code"), Map.entry("op", "EQ"),
                                Map.entry("value", "100"))
                ))
        );
    }

    private static Object manualRetry() {
        return linked(
                Map.entry("maxAttempts", 3),
                Map.entry("initialBackoffMs", 500),
                Map.entry("backoffMultiplier", 2.0),
                Map.entry("maxBackoffMs", 5_000),
                Map.entry("retryableStatusCodes", List.of(502, 503, 504, 408, 429)),
                Map.entry("retryOnIoError", true)
        );
    }

    private static Object manualResponseMapping() {
        return linked(
                Map.entry("upstreamRef",  "$.manualPaymentDisplayDetails.id"),
                Map.entry("upstreamCode", "$.status.code"),
                Map.entry("message",      "$.status.desc")
        );
    }

    private static Object manualErrorMapping() {
        return List.of(
                // code 105 — bad input (date format etc.); permanent, caller must fix the request.
                linked(Map.entry("path", "$.status.code"), Map.entry("value", "105"),
                        Map.entry("code", "MANUAL_PAYMENT_BAD_REQUEST"),
                        Map.entry("message", "upstream rejected: invalid field format"),
                        Map.entry("permanent", true)),
                // code 106 — dup protection (same user+amount+plate within 5 min); permanent until cool-off.
                linked(Map.entry("path", "$.status.code"), Map.entry("value", "106"),
                        Map.entry("code", "MANUAL_PAYMENT_DUPLICATE_WINDOW"),
                        Map.entry("message", "duplicate within 5-minute window — retry later"),
                        Map.entry("permanent", true))
        );
    }

    private static Object momoHeaders() {
        return linked(Map.entry("Content-Type", "application/json"));
    }

    private static Object momoBody() {
        return linked(
                Map.entry("paymentRef",         "${paymentRef}"),
                Map.entry("amount",             "${amount}"),
                Map.entry("paymentSPAccountId", "${paymentSPAccountId}"),
                Map.entry("destAccountId",      "${destAccountId}"),
                Map.entry("paymentSPId",        "${paymentSPId}"),
                Map.entry("destChargeId",       "${destChargeId}"),
                Map.entry("descr",              "${descr}"),
                Map.entry("initiatedByUserId",  "${initiatedByUserId}"),
                Map.entry("initiatedByMsisdn",  "${initiatedByMsisdn}")
        );
    }

    private static Object momoSuccess() {
        // 200 + REQUESTSTATUS in {"200","301"}:
        //   200 — immediate OK (synchronous success)
        //   301 — PIN prompt pushed, waiting on subscriber (PENDING_UPSTREAM)
        // Everything else — including 307 — is terminal failure per the upstream team and
        // falls through to {@link #momoErrorMapping}.
        return linked(
                Map.entry("expectedStatus", List.of(200)),
                Map.entry("bodyConditions", List.of(
                        linked(Map.entry("path", "$.REQUESTSTATUS"), Map.entry("op", "IN"),
                                Map.entry("value", List.of("200", "301")))
                ))
        );
    }

    private static Object momoRetry() {
        return linked(
                Map.entry("maxAttempts", 3),
                Map.entry("initialBackoffMs", 1_000),
                Map.entry("backoffMultiplier", 2.0),
                Map.entry("maxBackoffMs", 10_000),
                Map.entry("retryableStatusCodes", List.of(502, 503, 504, 408, 429, 500)),
                Map.entry("retryOnIoError", true)
        );
    }

    private static Object momoResponseMapping() {
        return linked(
                Map.entry("upstreamRef",    "$.paymentRef"),
                Map.entry("statusHint",     "$.REQUESTSTATUS"),
                Map.entry("statusDesc",     "$.REQUESTSTATUSDESC"),
                Map.entry("responderCode",  "$.RESPONDERSTATUS")
        );
    }

    private static Object momoErrorMapping() {
        return List.of(
                mapRow("$.REQUESTSTATUS", "307", "MOMO_UNKNOWN_SP_REQUEST","Unknown/new SP request — treated as failure per upstream", true),
                mapRow("$.REQUESTSTATUS", "400", "MOMO_REJECTED",         "Subscriber rejected the PIN prompt",    true),
                mapRow("$.REQUESTSTATUS", "401", "MOMO_UNAUTHORISED",     "Operator not authorised for this plate", true),
                mapRow("$.REQUESTSTATUS", "402", "MOMO_INSUFFICIENT",     "Insufficient balance",                   true),
                mapRow("$.REQUESTSTATUS", "403", "MOMO_CAP_REACHED",      "Daily/monthly MoMo cap reached",         true),
                mapRow("$.REQUESTSTATUS", "404", "MOMO_DEST_NOT_FOUND",   "Destination not found",                  true),
                mapRow("$.REQUESTSTATUS", "406", "MOMO_SP_MISMATCH",      "MSISDN not on the declared SP",          true),
                mapRow("$.REQUESTSTATUS", "408", "MOMO_PIN_TIMEOUT",      "Subscriber never confirmed PIN",         true),
                mapRow("$.REQUESTSTATUS", "409", "MOMO_DUPLICATE",        "Duplicate paymentRef (first call wins)", true),
                mapRow("$.REQUESTSTATUS", "500", "MOMO_UPSTREAM_ERROR",   "MoMo gateway internal error",            false),
                mapRow("$.REQUESTSTATUS", "503", "MOMO_UPSTREAM_OUTAGE",  "MoMo partner outage",                    false)
        );
    }

    private static Map<String, Object> mapRow(String path, String value, String code, String message, boolean permanent) {
        return linked(
                Map.entry("path", path),
                Map.entry("value", value),
                Map.entry("code", code),
                Map.entry("message", message),
                Map.entry("permanent", permanent)
        );
    }

    /* --------- payment methods --------- */

    private void seedMethodCash() {
        if (methodReadRepo.findByName(METHOD_CASH).isPresent()) {
            backfillAliasIcon(METHOD_CASH, "Cash", ICON_CASH);
            return;
        }
        if (reviveMethodIfSoftDeleted(METHOD_CASH, "Cash", ICON_CASH, PaymentKind.CASH, TPL_MANUAL,
                cashFormConfig(), cashResponseMapping(), 1)) return;
        PaymentMethod m = new PaymentMethod();
        m.setName(METHOD_CASH);
        m.setAlias("Cash");
        m.setIcon(ICON_CASH);
        m.setKind(PaymentKind.CASH);
        m.setIntegrationTemplate(TPL_MANUAL);
        m.setEnabled(true);
        m.setPriority(1);
        m.setFormConfig(UtilSerializer.toJsonNode(cashFormConfig()));
        m.setResponseMapping(UtilSerializer.toJsonNode(cashResponseMapping()));
        methodWriteRepo.save(m);
        log.info("seeded payment method {}", METHOD_CASH);
    }

    private void seedMethodMtn() {
        if (methodReadRepo.findByName(METHOD_MTN).isPresent()) {
            backfillAliasIcon(METHOD_MTN, "MTN MoMo", ICON_MTN);
            return;
        }
        if (reviveMethodIfSoftDeleted(METHOD_MTN, "MTN MoMo", ICON_MTN, PaymentKind.MOMO, TPL_MOMO,
                momoFormConfig(PAYMENT_SP_ID_MTN), momoResponseMappingMethod(), 2)) return;
        PaymentMethod m = new PaymentMethod();
        m.setName(METHOD_MTN);
        m.setAlias("MTN MoMo");
        m.setIcon(ICON_MTN);
        m.setKind(PaymentKind.MOMO);
        m.setIntegrationTemplate(TPL_MOMO);
        m.setEnabled(true);
        m.setPriority(2);
        m.setFormConfig(UtilSerializer.toJsonNode(momoFormConfig(PAYMENT_SP_ID_MTN)));
        m.setResponseMapping(UtilSerializer.toJsonNode(momoResponseMappingMethod()));
        methodWriteRepo.save(m);
        log.info("seeded payment method {}", METHOD_MTN);
    }

    private void seedMethodAirtel() {
        if (methodReadRepo.findByName(METHOD_AIRTEL).isPresent()) {
            backfillAliasIcon(METHOD_AIRTEL, "Airtel Money", ICON_AIRTEL);
            return;
        }
        if (reviveMethodIfSoftDeleted(METHOD_AIRTEL, "Airtel Money", ICON_AIRTEL, PaymentKind.MOMO, TPL_MOMO,
                momoFormConfig(PAYMENT_SP_ID_AIRTEL), momoResponseMappingMethod(), 3)) return;
        PaymentMethod m = new PaymentMethod();
        m.setName(METHOD_AIRTEL);
        m.setAlias("Airtel Money");
        m.setIcon(ICON_AIRTEL);
        m.setKind(PaymentKind.MOMO);
        m.setIntegrationTemplate(TPL_MOMO);
        m.setEnabled(true);
        m.setPriority(3);
        m.setFormConfig(UtilSerializer.toJsonNode(momoFormConfig(PAYMENT_SP_ID_AIRTEL)));
        m.setResponseMapping(UtilSerializer.toJsonNode(momoResponseMappingMethod()));
        methodWriteRepo.save(m);
        log.info("seeded payment method {}", METHOD_AIRTEL);
    }

    /**
     * Fill in {@code alias} + {@code icon} on an existing row ONLY when they're currently NULL —
     * so operator edits survive, but newly-added columns get their canonical defaults on boot
     * without a full row recreation.
     */
    private void backfillAliasIcon(String name, String alias, String icon) {
        Integer updated = jdbc.update(
                "UPDATE payment_methods SET alias = COALESCE(alias, ?), icon = COALESCE(icon, ?), " +
                        "updated_date = NOW() WHERE name = ? AND (alias IS NULL OR icon IS NULL)",
                alias, icon, name);
        if (updated != null && updated > 0) {
            log.info("backfilled alias/icon on existing payment method {}", name);
        }
    }

    private boolean reviveMethodIfSoftDeleted(String name, String alias, String icon,
                                              PaymentKind kind, String tpl,
                                              Object formConfig, Object responseMap, int priority) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payment_methods WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, name);
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE payment_methods SET deleted_at = NULL, enabled = TRUE, " +
                        "alias = ?, icon = ?, kind = ?, integration_template = ?, priority = ?, " +
                        "form_config = ?, response_mapping = ?, updated_date = NOW() WHERE name = ?",
                alias, icon, kind.name(), tpl, priority,
                UtilSerializer.toJsonString(formConfig), UtilSerializer.toJsonString(responseMap), name);
        log.info("revived soft-deleted payment method {}", name);
        return true;
    }

    /* --------- form configs --------- */

    /*
     * Correlation convention (see brainstorm notes):
     *   Parking-log CASH: paymentRef = ParkingLog.id,     id = PaymentTransaction.id
     *   Parking-log MOMO: destChargeId = ParkingLog.id,  paymentRef = PaymentTransaction.id
     *   Field-only CASH:  paymentRef = PaymentTransaction.id,  id = PaymentTransaction.id
     *   Field-only MOMO:  destChargeId = PaymentTransaction.id, paymentRef = PaymentTransaction.id
     *
     * Implementation: both methods accept an optional {@code parkingLogId} FORM field. The
     * correlation fields use FORM_OR_AUTO(path=parkingLogId, generator=TXN_ID), so the client
     * only sends parkingLogId when driving from a parking log; field-worker ad-hoc collection
     * omits it and the server fills in the transaction id instead.
     */

    private static List<Map<String, Object>> cashFormConfig() {
        return List.of(
                formField("amount",          "Amount",            "NUMBER", "^\\d+(\\.\\d{1,2})?$", 1, 10,  true,  source("FORM", null, null, null)),
                formField("dest_plate_num",  "Plate number",      "TEXT",   null,                   1, 16,  true,  source("FORM", null, null, null)),
                formField("paid_by",         "Paid by (optional)","TEXT",   null,                   0, 120, false, source("FORM", null, null, null)),
                // Optional — client sends when a parking log is in play; else server fills via FORM_OR_AUTO on paymentRef.
                formField("parkingLogId",    null,                "TEXT",   null,                   0, 60,  false, source("FORM", null, null, null)),
                // paymentRef = parkingLogId when available, else PaymentTransaction.id
                formField("paymentRef",      null,                "TEXT",   null,                   1, 60,  false, source("FORM_OR_AUTO", "parkingLogId", null, "TXN_ID")),
                // id = PaymentTransaction.id (always)
                formField("id",              null,                "TEXT",   null,                   1, 60,  false, source("AUTO", null, null, "TXN_ID")),
                formField("paymentDate",     null,                "TEXT",   null,                   0, 40,  false, source("AUTO", null, null, "NOW_UPSTREAM_DATETIME")),
                formField("savedDate",       null,                "TEXT",   null,                   0, 40,  false, source("AUTO", null, null, "NOW_UPSTREAM_DATETIME")),
                formField("savedBy",         null,                "TEXT",   null,                   1, 40,  false, source("TOKEN", "userId", null, null)),
                formField("savedByUserId",   null,                "TEXT",   null,                   1, 40,  false, source("TOKEN", "userId", null, null)),
                formField("savedByUserName", null,                "TEXT",   null,                   1, 40,  false, source("TOKEN", "userId", null, null)),
                formField("savedByName",     null,                "TEXT",   null,                   0, 120, false, source("TOKEN", "names", null, null))
        );
    }

    private static List<Map<String, Object>> momoFormConfig(String paymentSPId) {
        return List.of(
                formField("amount",             "Amount",         "NUMBER", "^\\d+$",              1, 10,  true,  source("FORM", null, null, null)),
                formField("paymentSPAccountId", "Payer MSISDN",   "TEXT",   "^2507[2-9]\\d{7}$", 12, 12,  true,  source("FORM", null, null, null)),
                formField("destAccountId",     "Plate number",    "TEXT",   null,                 1, 16,  true,  source("FORM", null, null, null)),
                formField("descr",             "Description",     "TEXT",   null,                 1, 60,  true,  source("FORM", null, null, null)),
                // Optional — client sends when a parking log is in play; else server uses TXN_ID for destChargeId.
                formField("parkingLogId",      null,              "TEXT",   null,                 0, 60,  false, source("FORM", null, null, null)),
                // destChargeId = parkingLogId when available, else PaymentTransaction.id
                formField("destChargeId",      null,              "TEXT",   null,                 1, 120, false, source("FORM_OR_AUTO", "parkingLogId", null, "TXN_ID")),
                // paymentRef = PaymentTransaction.id (upstream team will honour it across channels)
                formField("paymentRef",        null,              "TEXT",   null,                 1, 60,  false, source("AUTO", null, null, "TXN_ID")),
                formField("paymentSPId",       null,              "TEXT",   null,                 0, 8,   false, source("STATIC", null, paymentSPId, null)),
                formField("initiatedByUserId", null,              "TEXT",   null,                 1, 40,  false, source("TOKEN", "userId", null, null)),
                formField("initiatedByMsisdn", null,              "TEXT",   null,                 1, 20,  false, source("TOKEN", "phoneNumber", null, null))
        );
    }

    private static Map<String, Object> cashResponseMapping() {
        return linked(Map.entry("upstreamRef", "upstreamRef"), Map.entry("message", "message"));
    }

    private static Map<String, Object> momoResponseMappingMethod() {
        return linked(
                Map.entry("upstreamRef",   "upstreamRef"),
                Map.entry("statusHint",    "statusHint"),
                Map.entry("statusDesc",    "statusDesc"),
                Map.entry("responderCode", "responderCode")
        );
    }

    /* --------- helpers --------- */

    private static Map<String, Object> formField(String name, String alias, String type, String regex,
                                                 int min, int max, boolean visible,
                                                 Map<String, Object> valueSrc) {
        Map<String, Object> validation = new LinkedHashMap<>();
        if (regex != null) validation.put("regex", regex);
        validation.put("min", min);
        validation.put("max", max);
        validation.put("required", visible); // visible fields are required; hidden server-sourced are auto-populated
        return linked(
                Map.entry("fieldName", name),
                Map.entry("alias", alias == null ? "" : alias),
                Map.entry("typeConfiguration", linked(
                        Map.entry("type", type),
                        Map.entry("validation", validation)
                )),
                Map.entry("value", valueSrc),
                Map.entry("isVisible", visible)
        );
    }

    private static Map<String, Object> source(String src, String path, String value, String generator) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("source", src);
        if (path != null) out.put("path", path);
        if (value != null) out.put("value", value);
        if (generator != null) out.put("generator", generator);
        return out;
    }

    @SafeVarargs
    private static <V> Map<String, V> linked(Map.Entry<String, V>... entries) {
        Map<String, V> out = new LinkedHashMap<>();
        for (Map.Entry<String, V> e : entries) out.put(e.getKey(), e.getValue());
        return out;
    }
}
