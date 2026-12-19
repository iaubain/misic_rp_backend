package rw.misic.parkingmanager.marketplace.service.loader;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppSupport;
import rw.misic.parkingmanager.marketplace.repository.read.parking_manager.AppSupportReadRepository;
import rw.misic.parkingmanager.marketplace.repository.write.parking_manager.AppSupportWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One-shot seed of the default {@code MISIC_CONDUCTOR} support content. Idempotent by the
 * ops-label {@value #SEED_NAME}: once the row exists (any state) the seeder skips. Operators
 * are expected to edit the content via PATCH or publish a newer row (higher `createdDate` /
 * attached to a release); this seeder never overwrites.
 */
@Component
public class AppSupportSeeder {

    private static final Logger log = LoggerFactory.getLogger(AppSupportSeeder.class);

    public static final String SEED_NAME = "misic-conductor-default";
    public static final String SEED_APP_ID = "MISIC_CONDUCTOR";

    private final AppSupportReadRepository readRepo;
    private final AppSupportWriteRepository writeRepo;

    public AppSupportSeeder(AppSupportReadRepository readRepo,
                            AppSupportWriteRepository writeRepo) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seed() {
        if (readRepo.findFirstByNameAndDeletedAtIsNull(SEED_NAME).isPresent()) {
            log.debug("app_support seed '{}' already present — skipping", SEED_NAME);
            return;
        }

        AppSupport row = new AppSupport();
        row.setName(SEED_NAME);
        row.setAppId(SEED_APP_ID);
        row.setContentVersion(1);
        row.setContent(UtilSerializer.toJsonNode(defaultEnvelope()));
        row.setEnabled(true);
        writeRepo.save(row);
        log.info("seeded default AppSupport row '{}' for app {}", SEED_NAME, SEED_APP_ID);
    }

    /** Canonical envelope for the default row — mirror of the shape documented in §12.9. */
    private static Map<String, Object> defaultEnvelope() {
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("type", "rich_text");
        env.put("version", 1);
        env.put("content", defaultBlocks());
        return env;
    }

    private static List<Map<String, Object>> defaultBlocks() {
        List<Map<String, Object>> blocks = new ArrayList<>();
        blocks.add(block("heading", 0, "value", "MISIC Support", "level", 1));
        blocks.add(block("text", 1, "value",
                "Iyi ni app ikoreshwa n'abakozi ba MISIC. Niba hari ikifuzo cg ikibazo ugize uri gukoresha ino app watwandikira kuri:"));
        blocks.add(block("email", 2, "value", "iaubain@yahoo.fr",
                "display", "developper: iaubain@yahoo.fr"));
        blocks.add(block("email", 3, "value", "support@misic.org.rw",
                "display", "MISIC: support@misic.org.rw"));
        blocks.add(block("line_break", 4));
        blocks.add(block("bold", 5, "value", "Cg ukaduhamagera kuri:"));
        blocks.add(block("phone", 6, "value", "+250788490104",
                "display", "+250 788 490 104"));
        blocks.add(block("line_break", 7));
        blocks.add(block("text", 8, "value", "More info on our site:"));
        blocks.add(block("url", 9, "value", "https://misic.org.rw",
                "display", "www.misic.org.rw"));
        blocks.add(block("image", 10,
                "value", "https://cdn.misic.org.rw/help-map.png",
                "alt", "Office map"));
        blocks.add(block("button", 11,
                "value", "https://wa.me/250785534672",
                "label", "Chat on WhatsApp"));
        return blocks;
    }

    /** Insertion-ordered block builder — keeps the JSON keys in the order they're written here. */
    private static Map<String, Object> block(String type, int order, Object... pairs) {
        if ((pairs.length & 1) != 0) {
            throw new IllegalArgumentException("block(...): pairs must come in key/value pairs");
        }
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("type", type);
        b.put("order", order);
        for (int i = 0; i < pairs.length; i += 2) {
            b.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return b;
    }
}
