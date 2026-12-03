package rw.misic.parkingmanager.notification.service.loader;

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
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationProvider;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationProviderReadRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationProviderWriteRepository;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import rw.misic.parkingmanager.utilities.UtilSerializer;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Seeds the notification-owned integration templates — currently just the SMS send template.
 * The {@link rw.misic.parkingmanager.notification.service.sender.SmsNotificationSender} invokes
 * this template for every SMS envelope the dispatcher routes its way.
 *
 * <p>Idempotent on name; revives soft-deleted rows via native UPDATE (same pattern as the
 * payment + parking seeders).
 */
@Component
public class NotificationIntegrationTemplatesSeeder {

    private static final Logger log = LoggerFactory.getLogger(NotificationIntegrationTemplatesSeeder.class);

    public static final String TPL_SEND_SMS = "misic-send-sms";
    public static final String PROVIDER_NAME_SMS = "misic-sms-primary";

    public static final String URL_SEND_SMS =
            "http://197.243.19.154:20107/SMSServiceProvider/sendSMS";

    /** Static values baked into the integration template; dest + message come from caller context. */
    public static final String  SMS_SRC         = "MISIC";
    public static final int     SMS_WAIT        = 0;
    public static final long    SMS_CONTRACT_ID = 15_603_452L;

    private final IntegrationTemplateReadRepository templateReadRepo;
    private final IntegrationTemplateWriteRepository templateWriteRepo;
    private final NotificationProviderReadRepository providerReadRepo;
    private final NotificationProviderWriteRepository providerWriteRepo;
    private final JdbcTemplate jdbc;

    public NotificationIntegrationTemplatesSeeder(IntegrationTemplateReadRepository templateReadRepo,
                                                  IntegrationTemplateWriteRepository templateWriteRepo,
                                                  NotificationProviderReadRepository providerReadRepo,
                                                  NotificationProviderWriteRepository providerWriteRepo,
                                                  @Qualifier("parkingManagerWriteDataSource") DataSource ds) {
        this.templateReadRepo = templateReadRepo;
        this.templateWriteRepo = templateWriteRepo;
        this.providerReadRepo = providerReadRepo;
        this.providerWriteRepo = providerWriteRepo;
        this.jdbc = new JdbcTemplate(ds);
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seed() {
        widenKindEnumForSms();
        seedTemplate();
        seedSmsProvider();
    }

    /**
     * Operators normally provision {@code notification_providers} rows by hand, but SMS has
     * exactly one provider in play (the integration template above) and leaving it absent
     * means every SMS notification lands as FAILED "no SMS provider available". Seed a
     * default row on boot; operators can still edit or disable it from the API. Idempotent
     * on name — revives soft-deleted rows via native UPDATE.
     */
    private void seedSmsProvider() {
        if (providerReadRepo.findByName(PROVIDER_NAME_SMS).isPresent()) return;

        Integer deletedCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_providers WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, PROVIDER_NAME_SMS);
        String cfg = UtilSerializer.toJsonString(Map.of("integrationTemplate", TPL_SEND_SMS));
        if (deletedCount != null && deletedCount > 0) {
            jdbc.update("UPDATE notification_providers SET deleted_at = NULL, enabled = TRUE, " +
                            "kind = 'SMS', priority = 1, configuration = ?, updated_date = NOW() " +
                            "WHERE name = ?",
                    cfg, PROVIDER_NAME_SMS);
            log.info("revived soft-deleted SMS notification provider {}", PROVIDER_NAME_SMS);
            return;
        }
        NotificationProvider p = new NotificationProvider();
        p.setName(PROVIDER_NAME_SMS);
        p.setKind(NotificationKind.SMS);
        p.setEnabled(true);
        p.setPriority(1);
        p.setConfiguration(UtilSerializer.toJsonNode(Map.of("integrationTemplate", TPL_SEND_SMS)));
        providerWriteRepo.save(p);
        log.info("seeded SMS notification provider {} → {}", PROVIDER_NAME_SMS, TPL_SEND_SMS);
    }

    /**
     * {@code notification_messages.kind} and {@code notification_providers.kind} were DDL'd as
     * MySQL {@code ENUM('EMAIL','FIREBASE','KAFKA')} before SMS joined the pipeline, and
     * Hibernate's {@code ddl-auto=update} won't widen an existing ENUM. Add SMS idempotently
     * on each boot so older schemas pick it up without manual DBA work.
     */
    private void widenKindEnumForSms() {
        for (String table : new String[]{"notification_messages", "notification_messages_arch", "notification_providers"}) {
            String colType = jdbc.queryForObject(
                    "SELECT COLUMN_TYPE FROM information_schema.COLUMNS " +
                            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = 'kind'",
                    String.class, table);
            if (colType == null) continue;
            if (!colType.startsWith("enum(") || colType.contains("'SMS'")) continue;
            jdbc.update("ALTER TABLE " + table +
                    " MODIFY COLUMN kind enum('EMAIL','FIREBASE','KAFKA','SMS') NOT NULL");
            log.info("widened {}.kind enum to include SMS", table);
        }
    }

    private void seedTemplate() {
        if (templateReadRepo.findByName(TPL_SEND_SMS).isPresent()) return;
        if (reviveIfSoftDeleted()) return;

        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(TPL_SEND_SMS);
        t.setMethod("POST");
        t.setUrlTemplate(URL_SEND_SMS);
        t.setHeaders(UtilSerializer.toJsonNode(smsHeaders()));
        t.setBodyContentType("application/json");
        t.setBodyTemplate(UtilSerializer.toJsonNode(smsBody()));
        t.setTimeoutMs(15_000L);
        t.setRetry(UtilSerializer.toJsonNode(smsRetry()));
        t.setSuccessCriteria(UtilSerializer.toJsonNode(smsSuccess()));
        t.setResponseMapping(UtilSerializer.toJsonNode(smsResponseMapping()));
        t.setErrorMapping(UtilSerializer.toJsonNode(smsErrorMapping()));
        t.setEnabled(true);
        templateWriteRepo.save(t);
        log.info("seeded integration template {}", TPL_SEND_SMS);
    }

    private static Object smsHeaders() {
        return linked(Map.entry("Content-Type", "application/json"));
    }

    private static Object smsBody() {
        return linked(
                Map.entry("src",        SMS_SRC),
                Map.entry("dest",       "${dest}"),
                Map.entry("message",    "${message}"),
                Map.entry("wait",       SMS_WAIT),
                Map.entry("contractId", SMS_CONTRACT_ID)
        );
    }

    private static Object smsSuccess() {
        return linked(
                Map.entry("expectedStatus", List.of(200)),
                Map.entry("bodyConditions", List.of(
                        linked(Map.entry("path", "$.code"), Map.entry("op", "EQ"),
                                Map.entry("value", 100))
                ))
        );
    }

    private static Object smsRetry() {
        // SMS is a soft dependency — short burst retries only, don't block the dispatcher.
        return linked(
                Map.entry("maxAttempts", 3),
                Map.entry("initialBackoffMs", 500),
                Map.entry("backoffMultiplier", 2.0),
                Map.entry("maxBackoffMs", 5_000),
                Map.entry("retryableStatusCodes", List.of(500, 502, 503, 504, 408, 429)),
                Map.entry("retryOnIoError", true)
        );
    }

    private static Object smsResponseMapping() {
        return linked(
                Map.entry("upstreamCode", "$.code"),
                Map.entry("message",      "$.descr")
        );
    }

    private static Object smsErrorMapping() {
        return List.of(
                linked(Map.entry("path", "$.code"), Map.entry("code", "SMS_REJECTED"),
                        Map.entry("message", "upstream SMS gateway rejected"),
                        Map.entry("permanent", false))
        );
    }

    private boolean reviveIfSoftDeleted() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM integration_templates WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, TPL_SEND_SMS);
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE integration_templates SET deleted_at = NULL, enabled = TRUE, " +
                        "url_template = ?, headers = ?, body_template = ?, body_content_type = ?, " +
                        "success_criteria = ?, retry = ?, response_mapping = ?, error_mapping = ?, " +
                        "timeout_ms = ?, updated_date = NOW() WHERE name = ?",
                URL_SEND_SMS,
                UtilSerializer.toJsonString(smsHeaders()),
                UtilSerializer.toJsonString(smsBody()),
                "application/json",
                UtilSerializer.toJsonString(smsSuccess()),
                UtilSerializer.toJsonString(smsRetry()),
                UtilSerializer.toJsonString(smsResponseMapping()),
                UtilSerializer.toJsonString(smsErrorMapping()),
                15_000L,
                TPL_SEND_SMS);
        log.info("revived soft-deleted integration template {}", TPL_SEND_SMS);
        return true;
    }

    @SafeVarargs
    private static <V> Map<String, V> linked(Map.Entry<String, V>... entries) {
        Map<String, V> out = new LinkedHashMap<>();
        for (Map.Entry<String, V> e : entries) out.put(e.getKey(), e.getValue());
        return out;
    }
}
