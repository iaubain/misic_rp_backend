package rw.misic.parkingmanager.operations.service.loader;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.models.database.parking_manager.PlatePattern;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.PlatePatternReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.PlatePatternWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;

import javax.sql.DataSource;
import java.util.List;

/**
 * Seeds canonical country plate-pattern rows so the mobile has something to validate against
 * from day one. Operators edit through the normal CRUD endpoints; this seeder only fills in
 * missing / soft-deleted entries, never overwrites a live row.
 *
 * <p>Rwanda ships with the common formats; {@code OTHER} is a sentinel bypass row the mobile
 * can send as {@code countryCode=OTHER} when the plate is foreign — the service short-circuits
 * on that sentinel and skips regex validation entirely.
 */
@Component
public class PlatePatternDefaultsSeeder {

    private static final Logger log = LoggerFactory.getLogger(PlatePatternDefaultsSeeder.class);

    /** Canonical default rows — order matters for {@code sort_order}. */
    public static final List<Default> DEFAULTS = List.of(
            new Default(
                    "Rwanda", "RW", "🇷🇼", null, 1,
                    List.of(
                            // RAx 000 x — the standard private/commercial format (RAA123A, RAD 456 B, …)
                            "^R[A-Z]{2}\\d{3}[A-Z]$",
                            // RAx 0000 — numeric-only short plate (motos / older issues)
                            "^R[A-Z]{2}\\d{3,4}$",
                            // GR 000 — Government
                            "^GR\\s?\\d{3,4}$",
                            // UN 000 — UN mission
                            "^UN\\s?\\d{3,4}$",
                            // CD 000 — Diplomatic corps
                            "^CD\\s?\\d{3,4}$",
                            // IT 000 — Transit
                            "^IT\\s?\\d{3,4}$"
                    )
            ),
            // Sentinel: operator-selected "Others" — empty patterns means pass-through.
            new Default("Others", "OTHER", "🌐", null, 99, List.of())
    );

    private final PlatePatternReadRepository readRepo;
    private final PlatePatternWriteRepository writeRepo;
    private final JdbcTemplate jdbc;

    public PlatePatternDefaultsSeeder(PlatePatternReadRepository readRepo,
                                      PlatePatternWriteRepository writeRepo,
                                      @Qualifier("parkingManagerWriteDataSource") DataSource ds) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.jdbc = new JdbcTemplate(ds);
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seed() {
        int created = 0, revived = 0, skipped = 0;
        for (Default d : DEFAULTS) {
            if (readRepo.findByCountryCode(d.countryCode()).isPresent()) { skipped++; continue; }
            if (reviveIfSoftDeleted(d)) { revived++; continue; }
            PlatePattern p = new PlatePattern();
            p.setCountry(d.country());
            p.setCountryCode(d.countryCode());
            p.setFlagLocal(d.flagLocal());
            p.setFlagUrl(d.flagUrl());
            p.setSortOrder(d.sortOrder());
            p.setPatterns(UtilSerializer.toJsonNode(d.patterns()));
            writeRepo.save(p);
            created++;
            log.info("seeded plate pattern {} ({})", d.countryCode(), d.country());
        }
        log.info("plate pattern seeder: {} created, {} revived, {} present (out of {} defaults)",
                created, revived, skipped, DEFAULTS.size());
    }

    private boolean reviveIfSoftDeleted(Default d) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM plate_patterns WHERE country_code = ? AND deleted_at IS NOT NULL",
                Integer.class, d.countryCode());
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE plate_patterns SET deleted_at = NULL, " +
                        "country = ?, flag_local = ?, flag_url = ?, sort_order = ?, patterns = ?, " +
                        "updated_date = NOW() WHERE country_code = ?",
                d.country(), d.flagLocal(), d.flagUrl(), d.sortOrder(),
                UtilSerializer.toJsonString(d.patterns()), d.countryCode());
        log.info("revived soft-deleted plate pattern {}", d.countryCode());
        return true;
    }

    public record Default(String country, String countryCode, String flagLocal, String flagUrl,
                          int sortOrder, List<String> patterns) {}
}
