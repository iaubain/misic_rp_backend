package rw.misic.parkingmanager.notification.service.loader;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationTemplateReadRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationTemplateWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;

/**
 * Seeds the canonical {@code INSPECTION_CALL} template if the row is absent. Idempotent:
 * on every startup the read path short-circuits once the row exists, so operators can
 * safely edit the template via {@code /api/v1/notification/template} without having
 * their changes clobbered on the next boot.
 */
@Component
public class NotificationTemplateSeeder {

    private static final Logger log = LoggerFactory.getLogger(NotificationTemplateSeeder.class);

    public static final String INSPECTION_CALL = "INSPECTION_CALL";

    private final NotificationTemplateReadRepository readRepo;
    private final NotificationTemplateWriteRepository writeRepo;

    public NotificationTemplateSeeder(
            NotificationTemplateReadRepository readRepo,
            NotificationTemplateWriteRepository writeRepo
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seedIfMissing() {
        if (readRepo.findByName(INSPECTION_CALL).isPresent()) {
            log.debug("template {} already exists — skip seed", INSPECTION_CALL);
            return;
        }
        NotificationTemplate t = new NotificationTemplate();
        t.setName(INSPECTION_CALL);
        t.setSubject("Inspection required");
        t.setBody("Please confirm vehicle ${plate} is still in parking");
        t.setKinds(UtilSerializer.toJsonNode(new String[]{"FIREBASE", "KAFKA"}));
        t.setMetadata(UtilSerializer.toJsonNode(new java.util.LinkedHashMap<>() {{
            put("priority", "HIGH");
            put("ttl", "86400s");
            put("data", new java.util.LinkedHashMap<>() {{
                put("event_id", "${eventId}");
                put("parking_log_id", "${parkingLogId}");
                put("vehicle_plate", "${plate}");
            }});
        }}));
        t.setEnabled(true);
        writeRepo.save(t);
        log.info("seeded notification template {}", INSPECTION_CALL);
    }
}
