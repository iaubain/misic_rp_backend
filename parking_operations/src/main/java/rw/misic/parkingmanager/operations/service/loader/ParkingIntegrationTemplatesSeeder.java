package rw.misic.parkingmanager.operations.service.loader;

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
import rw.misic.parkingmanager.utilities.UtilSerializer;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Seeds the two parking-ops integration templates used by the balance + billing bridges.
 *
 * <ul>
 *   <li>{@value #TPL_GET_DEBT} — POST plate-number as raw text, response is a plain
 *       string number like {@code "-1320.0"}. Retried 12 times.</li>
 *   <li>{@value #TPL_RECORD_BILLING} — POST JSON ticket payload; {@code code 100} = success,
 *       {@code 101} = duplicate (idempotent success). Retried 12 times.</li>
 * </ul>
 *
 * Idempotent on name; revives a soft-deleted row rather than inserting a duplicate.
 */
@Component
public class ParkingIntegrationTemplatesSeeder {

    private static final Logger log = LoggerFactory.getLogger(ParkingIntegrationTemplatesSeeder.class);

    public static final String TPL_GET_DEBT        = "misic-get-vehicle-debt";
    public static final String TPL_RECORD_BILLING  = "misic-record-parking-billing";
    public static final String TPL_GET_CONTACT     = "misic-get-vehicle-contact";
    public static final String TPL_SUBSCRIPTION_INQUIRY = "misic-subscription-inquiry";

    public static final String URL_GET_DEBT =
            "http://197.243.18.7:20108/RequestsDispatcherV2/RequestsHandler";
    public static final String URL_RECORD_BILLING =
            "http://197.243.19.251:20108/KVCSParkingTicketsManager/TicketsManager/loadTicket";
    /** Same dispatcher host as debt; the cmd header selects which handler runs on the other side. */
    public static final String URL_GET_CONTACT =
            "http://197.243.18.7:20108/RequestsDispatcherV2/RequestsHandler";
    public static final String URL_SUBSCRIPTION_INQUIRY =
            "https://api-parking.galaxygroup.biz/api/v1/ticketManager/subscription/active?plate=${plateNumber}";

    private final IntegrationTemplateReadRepository templateReadRepo;
    private final IntegrationTemplateWriteRepository templateWriteRepo;
    private final JdbcTemplate jdbc;

    public ParkingIntegrationTemplatesSeeder(IntegrationTemplateReadRepository templateReadRepo,
                                             IntegrationTemplateWriteRepository templateWriteRepo,
                                             @Qualifier("parkingManagerWriteDataSource") DataSource ds) {
        this.templateReadRepo = templateReadRepo;
        this.templateWriteRepo = templateWriteRepo;
        this.jdbc = new JdbcTemplate(ds);
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seed() {
        migrateWildcardContentType();
        seedGetDebt();
        seedRecordBilling();
        seedGetContact();
        seedSubscriptionInquiry();
    }

    // Earlier boot-ups seeded debt + contact with bodyContentType="*/*" because that's what
    // curl allows. Spring's RestClient rejects wildcard outgoing content types, so those calls
    // were failing with UPSTREAM_IO_ERROR. Backfill the rows to text/plain on every boot so
    // older DBs heal themselves (one-shot; no-op once the migration has already run).
    private void migrateWildcardContentType() {
        int updated = jdbc.update(
                "UPDATE integration_templates SET body_content_type = 'text/plain', updated_date = NOW() " +
                        "WHERE name IN (?, ?) AND body_content_type = '*/*'",
                TPL_GET_DEBT, TPL_GET_CONTACT);
        if (updated > 0) {
            log.info("migrated {} integration template row(s) from body_content_type '*/*' → 'text/plain'", updated);
        }
    }

    /* -------------------- get vehicle debt -------------------- */

    private void seedGetDebt() {
        if (templateReadRepo.findByName(TPL_GET_DEBT).isPresent()) return;
        if (reviveIfSoftDeleted(TPL_GET_DEBT, URL_GET_DEBT, debtHeaders(),
                "${plateNumber}", debtSuccess(), parkingRetry(), debtResponseMapping(),
                null, 30_000L, "text/plain")) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_GET_DEBT);
        t.setMethod("POST");
        t.setUrlTemplate(URL_GET_DEBT);
        t.setHeaders(UtilSerializer.toJsonNode(debtHeaders()));
        t.setBodyContentType("text/plain");
        // Raw plate string — body is the placeholder "${plateNumber}", executor renders+sends it
        // unquoted because bodyContentType is "*/*".
        t.setBodyTemplate(UtilSerializer.toJsonNode("${plateNumber}"));
        t.setTimeoutMs(30_000L);
        t.setRetry(UtilSerializer.toJsonNode(parkingRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(debtSuccess()));
        t.setResponseMapping(UtilSerializer.toJsonNode(debtResponseMapping()));
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_GET_DEBT);
    }

    private static Object debtHeaders() {
        return linked(
                Map.entry("cmd", "013"),
                Map.entry("Domain", "KvcsAccounts"),
                Map.entry("Content-Type", "*/*")
        );
    }

    /** Any 200 is success — upstream emits a bare numeric string; empty-body still counts. */
    private static Object debtSuccess() {
        return linked(Map.entry("expectedStatus", List.of(200)));
    }

    /** Response is a plain-text number — no JSON path to apply. Consumers read rawBody. */
    private static Object debtResponseMapping() {
        return linked();
    }

    /* -------------------- get vehicle contact -------------------- */

    private void seedGetContact() {
        if (templateReadRepo.findByName(TPL_GET_CONTACT).isPresent()) return;
        if (reviveIfSoftDeleted(TPL_GET_CONTACT, URL_GET_CONTACT, contactHeaders(),
                "${plateNumber}", contactSuccess(), parkingRetry(), null,
                null, 30_000L, "text/plain")) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_GET_CONTACT);
        t.setMethod("POST");
        t.setUrlTemplate(URL_GET_CONTACT);
        t.setHeaders(UtilSerializer.toJsonNode(contactHeaders()));
        t.setBodyContentType("text/plain");
        t.setBodyTemplate(UtilSerializer.toJsonNode("${plateNumber}"));
        t.setTimeoutMs(30_000L);
        t.setRetry(UtilSerializer.toJsonNode(parkingRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(contactSuccess()));
        // Response is a JSON array of address objects — consumers read the raw body; no JSONPath mapping.
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_GET_CONTACT);
    }

    private static Object contactHeaders() {
        return linked(
                Map.entry("cmd", "012"),
                Map.entry("Domain", "KvcsAccounts"),
                Map.entry("Content-Type", "*/*")
        );
    }

    /** 200 is enough — an empty array is still a legitimate "no contact known" answer. */
    private static Object contactSuccess() {
        return linked(Map.entry("expectedStatus", List.of(200)));
    }

    /* -------------------- record parking billing -------------------- */

    private void seedRecordBilling() {
        if (templateReadRepo.findByName(TPL_RECORD_BILLING).isPresent()) return;
        if (reviveIfSoftDeleted(TPL_RECORD_BILLING, URL_RECORD_BILLING, billingHeaders(),
                billingBody(), billingSuccess(), parkingRetry(), billingResponseMapping(),
                billingErrorMapping(), 30_000L, "application/json")) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_RECORD_BILLING);
        t.setMethod("POST");
        t.setUrlTemplate(URL_RECORD_BILLING);
        t.setHeaders(UtilSerializer.toJsonNode(billingHeaders()));
        t.setBodyContentType("application/json");
        t.setBodyTemplate(UtilSerializer.toJsonNode(billingBody()));
        t.setTimeoutMs(30_000L);
        t.setRetry(UtilSerializer.toJsonNode(parkingRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(billingSuccess()));
        t.setResponseMapping(UtilSerializer.toJsonNode(billingResponseMapping()));
        t.setErrorMapping(UtilSerializer.toJsonNode(billingErrorMapping()));
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_RECORD_BILLING);
    }

    private static Object billingHeaders() {
        return linked(
                Map.entry("Domain", "kvcsServices"),
                Map.entry("CMD", "001"),
                Map.entry("Content-Type", "application/json")
        );
    }

    private static Object billingBody() {
        return linked(
                Map.entry("requestId",        "${requestId}"),
                Map.entry("ticketId",         "${ticketId}"),
                Map.entry("requestorUserId",  "${requestorUserId}"),
                Map.entry("conductorId",      "${conductorId}"),
                Map.entry("plateNumber",      "${plateNumber}"),
                Map.entry("brandName",        "${brandName}"),
                Map.entry("ticketAmount",     "${ticketAmount}"),
                Map.entry("parkingId",        "${parkingId}"),
                Map.entry("startTime",        "${startTime}"),
                Map.entry("endTime",          "${endTime}")
        );
    }

    /**
     * Success when {@code code ∈ {100, 101}} — 101 ("Duplicate Request id") is treated as an
     * idempotent success so retries of the same ticketId don't flip the log to FAILED.
     */
    private static Object billingSuccess() {
        return linked(
                Map.entry("expectedStatus", List.of(200)),
                Map.entry("bodyConditions", List.of(
                        linked(Map.entry("path", "$.code"), Map.entry("op", "IN"),
                                Map.entry("value", List.of(100, 101)))
                ))
        );
    }

    private static Object billingResponseMapping() {
        return linked(
                Map.entry("upstreamCode", "$.code"),
                Map.entry("message",      "$.descr")
        );
    }

    private static Object billingErrorMapping() {
        return List.of(
                linked(Map.entry("path", "$.code"), Map.entry("code", "BILLING_REJECTED"),
                        Map.entry("message", "upstream rejected the billing load"),
                        Map.entry("permanent", false))
        );
    }

    /* -------------------- subscription inquiry -------------------- */

    private void seedSubscriptionInquiry() {
        if (templateReadRepo.findByName(TPL_SUBSCRIPTION_INQUIRY).isPresent()) return;
        if (reviveIfSoftDeleted(TPL_SUBSCRIPTION_INQUIRY, URL_SUBSCRIPTION_INQUIRY,
                subscriptionHeaders(), null, subscriptionSuccess(), parkingRetry(), null,
                null, 10_000L, null)) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_SUBSCRIPTION_INQUIRY);
        t.setMethod("GET");
        t.setUrlTemplate(URL_SUBSCRIPTION_INQUIRY);
        t.setHeaders(UtilSerializer.toJsonNode(subscriptionHeaders()));
        // GET — no body, no content type.
        t.setTimeoutMs(10_000L);
        t.setRetry(UtilSerializer.toJsonNode(parkingRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(subscriptionSuccess()));
        // Pass-through: callers read the raw body (JSON object). No JSONPath remap.
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_SUBSCRIPTION_INQUIRY);
    }

    private static Object subscriptionHeaders() {
        return linked(
                Map.entry("Accept", "application/json"),
                Map.entry("Content-Type", "application/json")
        );
    }

    /**
     * 200 + a non-null {@code $.plateNum} in the body means "has an active (or at least known)
     * subscription record". 200 with a missing plateNum is a hit-but-no-subscription answer and
     * must NOT be treated as success — the error-mapping path then classifies it.
     */
    private static Object subscriptionSuccess() {
        return linked(
                Map.entry("expectedStatus", List.of(200)),
                Map.entry("bodyConditions", List.of(
                        linked(Map.entry("path", "$.plateNum"), Map.entry("op", "IS_NOT_NULL"))
                ))
        );
    }

    /* -------------------- shared retry -------------------- */

    /** 12 attempts with exponential backoff, retry on IO error + common transient codes. */
    private static Object parkingRetry() {
        return linked(
                Map.entry("maxAttempts", 12),
                Map.entry("initialBackoffMs", 1_000),
                Map.entry("backoffMultiplier", 2.0),
                Map.entry("maxBackoffMs", 60_000),
                Map.entry("retryableStatusCodes", List.of(500, 502, 503, 504, 408, 429)),
                Map.entry("retryOnIoError", true)
        );
    }

    /* -------------------- revival of soft-deleted -------------------- */

    private boolean reviveIfSoftDeleted(String name, String url, Object headers, Object body,
                                        Object success, Object retry, Object responseMap,
                                        Object errMap, long timeoutMs, String contentType) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM integration_templates WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, name);
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE integration_templates SET deleted_at = NULL, enabled = TRUE, " +
                        "url_template = ?, headers = ?, body_template = ?, body_content_type = ?, " +
                        "success_criteria = ?, retry = ?, response_mapping = ?, error_mapping = ?, " +
                        "timeout_ms = ?, updated_date = NOW() WHERE name = ?",
                url, UtilSerializer.toJsonString(headers), UtilSerializer.toJsonString(body),
                contentType, UtilSerializer.toJsonString(success), UtilSerializer.toJsonString(retry),
                UtilSerializer.toJsonString(responseMap),
                errMap == null ? null : UtilSerializer.toJsonString(errMap),
                timeoutMs, name);
        log.info("revived soft-deleted integration template {}", name);
        return true;
    }

    @SafeVarargs
    private static <V> Map<String, V> linked(Map.Entry<String, V>... entries) {
        Map<String, V> out = new LinkedHashMap<>();
        for (Map.Entry<String, V> e : entries) out.put(e.getKey(), e.getValue());
        return out;
    }
}
