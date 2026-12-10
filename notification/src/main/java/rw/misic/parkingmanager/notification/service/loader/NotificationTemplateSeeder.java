package rw.misic.parkingmanager.notification.service.loader;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationTemplateReadRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationTemplateWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Seeds the canonical set of notification templates on startup if missing. Idempotent —
 * an existing row with the same {@code name} is left untouched so operator edits via
 * {@code /api/v1/notification/template} survive restarts.
 *
 * <p>Pair with {@link NotificationTemplateHealthIndicator} to surface drift on
 * {@code /management/health} (missing rows, disabled flag, etc.).
 */
@Component
public class NotificationTemplateSeeder {

    private static final Logger log = LoggerFactory.getLogger(NotificationTemplateSeeder.class);

    /** Canonical set — shared with the health indicator so there's one source of truth. */
    public static final List<Default> DEFAULTS = List.of(
            // data.type is the mobile-side discriminator — the client routes on it without
            // having to parse the title/body copy. Every FCM template below carries one.
            new Default(
                    "INSPECTION_CALL",
                    "Inspection required",
                    "Please confirm vehicle ${plate} is still in parking",
                    List.of("FIREBASE", "KAFKA"),
                    linked(Map.entry("priority", "HIGH"),
                           Map.entry("ttl", "86400s"),
                           Map.entry("data", linked(
                                   Map.entry("type", "INSPECTION_CALL"),
                                   Map.entry("event_id", "${eventId}"),
                                   Map.entry("parking_log_id", "${parkingLogId}"),
                                   Map.entry("vehicle_plate", "${plate}"))))
            ),
            new Default(
                    "PARK_IN_CONFIRMATION",
                    "Vehicle parked in",
                    "Vehicle ${plate} parked in at ${time}. Tariff: ${tariff}",
                    List.of("FIREBASE"),
                    linked(Map.entry("priority", "NORMAL"),
                           Map.entry("ttl", "3600s"),
                           Map.entry("data", linked(
                                   Map.entry("type", "PARK_IN_CONFIRMATION"),
                                   Map.entry("event_id", "${eventId}"),
                                   Map.entry("parking_log_id", "${parkingLogId}"),
                                   Map.entry("vehicle_plate", "${plate}"))))
            ),
            new Default(
                    "PARK_OUT_COMPLETED",
                    "Parking receipt",
                    "Vehicle ${plate} parked out at ${time}. Total charge: ${amount} RWF",
                    List.of("FIREBASE", "KAFKA"),
                    linked(Map.entry("priority", "NORMAL"),
                           Map.entry("ttl", "86400s"),
                           Map.entry("data", linked(
                                   Map.entry("type", "PARK_OUT_COMPLETED"),
                                   Map.entry("event_id", "${eventId}"),
                                   Map.entry("parking_log_id", "${parkingLogId}"),
                                   Map.entry("vehicle_plate", "${plate}"),
                                   Map.entry("amount", "${amount}"))))
            ),
            new Default(
                    "SESSION_LOGGED_OUT",
                    "Signed out",
                    "Your session was ended. Sign in again if this wasn't you.",
                    List.of("FIREBASE"),
                    linked(Map.entry("priority", "HIGH"),
                           Map.entry("ttl", "86400s"),
                           Map.entry("data", linked(
                                   Map.entry("type", "SESSION_LOGGED_OUT"),
                                   Map.entry("event_id", "${eventId}"),
                                   Map.entry("session_id", "${sessionId}"))))
            ),
            /* Silent FCM nudge — asks the mobile to immediately POST /api/v1/location.
             * No subject/body copy so Android doesn't show a visible notification; data
             * payload is what the client keys on. TTL short (10 min) because a stale
             * probe is useless — the next cycle picks the device up anyway. */
            new Default(
                    "LOCATION_PROBE",
                    null,
                    null,
                    List.of("FIREBASE"),
                    linked(Map.entry("priority", "HIGH"),
                           Map.entry("ttl", "600s"),
                           Map.entry("data", linked(
                                   Map.entry("type", "LOCATION_PROBE"),
                                   Map.entry("event_id", "${eventId}"),
                                   Map.entry("session_id", "${sessionId}"),
                                   Map.entry("device_serial_number", "${deviceSerialNumber}"))))
            ),
            /* FCM nudge to make the mobile re-check for an app update out-of-band.
             * Carries the target build identity + downloadUrl so the mobile can act
             * without calling /checkUpdate first; TTL is 1 day since the mobile may be
             * offline when ops publish. forceUpdate is a string ("true"/"false") to
             * match the checkUpdate shape; placeholders filled by the caller. */
            new Default(
                    "APP_UPDATE_AVAILABLE",
                    null,
                    null,
                    List.of("FIREBASE"),
                    linked(Map.entry("priority", "HIGH"),
                           Map.entry("ttl", "86400s"),
                           Map.entry("data", linked(
                                   Map.entry("type", "APP_UPDATE_AVAILABLE"),
                                   Map.entry("app_name", "${appName}"),
                                   Map.entry("package_name", "${packageName}"),
                                   Map.entry("country_code", "${countryCode}"),
                                   Map.entry("version_code", "${versionCode}"),
                                   Map.entry("force_update", "${forceUpdate}"),
                                   Map.entry("download_url", "${downloadUrl}"))))
            ),
            /* ---- Owner-notify SMS: CAR_IN_ACTION  (lang-prefixed names resolved by VehicleOwnerNotifyBridge) ---- */
            new Default(
                    "FR_CAR_IN_ACTION", null,
                    "${contactName} l'auto avec:${numberPlate} est garé ${session.deployment.zone.name}/${parkInTime} by: ${session.profile.msisdn}",
                    List.of("SMS"), linked()
            ),
            new Default(
                    "EN_CAR_IN_ACTION", null,
                    "${contactName} a car with:${numberPlate} gets in the parking ${session.deployment.zone.name}/${parkInTime} by: ${session.profile.msisdn}",
                    List.of("SMS"), linked()
            ),
            new Default(
                    "RW_CAR_IN_ACTION", null,
                    "${contactName} imodoka ifite:${numberPlate} ishyizwe muri parkingi ${session.deployment.zone.name}/${parkInTime} by: ${session.profile.msisdn}",
                    List.of("SMS"), linked()
            ),
            /* ---- Owner-notify SMS: CAR_OUT_ACTION ---- */
            new Default(
                    "FR_CAR_OUT_ACTION", null,
                    "${contactName} l'auto avec:${numberPlate} est sorti du parking ${session.deployment.zone.name}/${parkInTime} by: ${session.profile.msisdn}",
                    List.of("SMS"), linked()
            ),
            new Default(
                    "EN_CAR_OUT_ACTION", null,
                    "${contactName} a car with:${numberPlate} gets out of the parking ${session.deployment.zone.name}/${parkInTime} by: ${session.profile.msisdn}",
                    List.of("SMS"), linked()
            ),
            new Default(
                    "RW_CAR_OUT_ACTION", null,
                    "${contactName} imodoka ifite:${numberPlate} ivanywe muri parkingi ${session.deployment.zone.name}/${parkInTime} by: ${session.profile.msisdn}",
                    List.of("SMS"), linked()
            )
    );

    // Mobile relies on data.type to route pushes; earlier seeds predate the discriminator.
    private static final List<String> FCM_TEMPLATES_WITH_TYPE = List.of(
            "INSPECTION_CALL", "PARK_IN_CONFIRMATION", "PARK_OUT_COMPLETED", "SESSION_LOGGED_OUT",
            "LOCATION_PROBE", "APP_UPDATE_AVAILABLE");

    private final NotificationTemplateReadRepository readRepo;
    private final NotificationTemplateWriteRepository writeRepo;
    private final JdbcTemplate jdbc;

    public NotificationTemplateSeeder(
            NotificationTemplateReadRepository readRepo,
            NotificationTemplateWriteRepository writeRepo,
            @Qualifier("parkingManagerWriteDataSource") DataSource writeDs
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.jdbc = new JdbcTemplate(writeDs);
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seedIfMissing() {
        backfillFcmDataType();
        int created = 0;
        int revived = 0;
        int skipped = 0;
        for (Default d : DEFAULTS) {
            // Live row? skip.
            if (readRepo.findByName(d.name()).isPresent()) {
                skipped++;
                continue;
            }
            // Soft-deleted row exists? revive it instead of inserting (would collide on the unique name).
            // Done via native UPDATE because entities loaded past the @SQLRestriction filter come back
            // detached — writeRepo.save() would treat them as transient and attempt an INSERT.
            Integer deletedCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM notification_templates WHERE name = ? AND deleted_at IS NOT NULL",
                    Integer.class, d.name());
            if (deletedCount != null && deletedCount > 0) {
                // MariaDB's JSON type is a LONGTEXT alias (no CAST needed). A plain JSON string binds fine.
                jdbc.update(
                        "UPDATE notification_templates SET deleted_at = NULL, enabled = TRUE, " +
                                "subject = ?, body = ?, kinds = ?, metadata = ?, updated_date = NOW() " +
                                "WHERE name = ?",
                        d.subject(), d.body(),
                        UtilSerializer.toJsonString(d.kinds()),
                        UtilSerializer.toJsonString(d.metadata()),
                        d.name());
                revived++;
                log.info("revived soft-deleted template {}", d.name());
                continue;
            }
            NotificationTemplate t = new NotificationTemplate();
            t.setName(d.name());
            t.setSubject(d.subject());
            t.setBody(d.body());
            t.setKinds(UtilSerializer.toJsonNode(d.kinds().toArray(new String[0])));
            t.setMetadata(UtilSerializer.toJsonNode(d.metadata()));
            t.setEnabled(true);
            writeRepo.save(t);
            created++;
            log.info("seeded notification template {}", d.name());
        }
        log.info("notification template seeder: {} created, {} revived, {} already present (out of {} defaults)",
                created, revived, skipped, DEFAULTS.size());
    }

    /**
     * One-shot migration: force-sets {@code metadata.data.type} on the four FCM templates
     * so mobile clients can route on it even for DBs seeded before the discriminator existed.
     * Idempotent — only touches rows that lack the key.
     */
    private void backfillFcmDataType() {
        for (String tpl : FCM_TEMPLATES_WITH_TYPE) {
            Integer touched = jdbc.update(
                    "UPDATE notification_templates " +
                            "SET metadata = JSON_SET(metadata, '$.data.type', ?), updated_date = NOW() " +
                            "WHERE name = ? AND deleted_at IS NULL " +
                            "AND JSON_EXTRACT(metadata, '$.data.type') IS NULL",
                    tpl, tpl);
            if (touched != null && touched > 0) {
                log.info("backfilled data.type='{}' on notification template {}", tpl, tpl);
            }
        }
    }

    public record Default(String name, String subject, String body,
                          List<String> kinds, Map<String, Object> metadata) {
    }

    @SafeVarargs
    private static Map<String, Object> linked(Map.Entry<String, Object>... entries) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : entries) out.put(e.getKey(), e.getValue());
        return out;
    }
}
