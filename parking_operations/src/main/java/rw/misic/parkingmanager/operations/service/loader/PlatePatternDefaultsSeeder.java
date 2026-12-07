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

    /** Canonical default rows — order matters for {@code sort_order}. Flag glyph lives in
     *  {@code flagLocal} so clients that don't ship drawable assets can render it as text. */
    public static final List<Default> DEFAULTS = List.of(
            new Default(
                    "Rwanda", "RW", "🇷🇼", null, 1,
                    List.of(
                            // RA[A-C] x 000 x — private/commercial (RAA123A, RAB456B, RAC789C)
                            "^R[A-C][A-Z][0-9]{3}[A-Z]$",
                            // Rx 000 x — older short form still in circulation
                            "^R[A-Z][0-9]{3}[A-Z]$",
                            // RNP 000 x — Rwanda National Police
                            "^RNP[0-9]{3}[A-Z]$",
                            // RDF 000 x — Rwanda Defence Force
                            "^RDF[0-9]{3}[A-Z]$",
                            // GOV 000 xx — Government
                            "^GOV[0-9]{3}[A-Z]{2}$",
                            // GR 000 x — alternate Government series
                            "^GR[0-9]{3}[A-Z]$",
                            // IT 000 x(x) — Transit / Imports
                            "^IT[0-9]{3}[A-Z]{1,2}$"
                    )
            ),
            new Default(
                    "Burundi", "BI", "🇧🇮", null, 2,
                    List.of(
                            "^BU[A-Z][0-9]{4}[A-Z]$",
                            "^BU[A-Z]{2}[0-9]{4}$"
                    )
            ),
            new Default(
                    "Uganda", "UG", "🇺🇬", null, 3,
                    List.of(
                            "^U[A-Z][0-9]{3}[A-Z]$",
                            "^U[A-Z]{2}[0-9]{3}[A-Z]$"
                    )
            ),
            new Default(
                    "Tanzania", "TZ", "🇹🇿", null, 4,
                    List.of(
                            "^[A-Z]{3}[0-9]{4}$",
                            "^T[0-9]{3}[A-Z]{3}$",
                            "^[A-Z][0-9]{3}[A-Z]{3}$",
                            "^T[A-Z]{2}[0-9]{3}$",
                            "^[A-Z]{2}[A-Z]{5}$",
                            "^T[0-9]{4}[A-Z]{3}$"
                    )
            ),
            new Default(
                    "South Sudan", "SS", "🇸🇸", null, 5,
                    List.of(
                            "^SSD[0-9]{3}[A-Z]{1,2}$",
                            "^SSC[0-9]{3}[A-Z]$",
                            "^CE[0-9]{3}[A-Z]{1,2}$"
                    )
            ),
            // Sentinel: operator-selected "Others" — empty patterns means pass-through.
            new Default("Others", "OTHER", "🌐", null, 6, List.of())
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
