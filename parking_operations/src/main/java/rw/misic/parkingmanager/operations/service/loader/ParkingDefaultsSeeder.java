package rw.misic.parkingmanager.operations.service.loader;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.models.common.VehicleTypeProvenance;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingDefaults;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingDefaultsReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingDefaultsWriteRepository;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.TariffReadRepository;
import rw.misic.parkingmanager.tariff.repository.read.parking_manager.VehicleTypeReadRepository;
import rw.misic.parkingmanager.tariff.repository.write.parking_manager.TariffWriteRepository;
import rw.misic.parkingmanager.tariff.repository.write.parking_manager.VehicleTypeWriteRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Seeds the canonical vehicle-type + tariff + runtime-config set used by the parking
 * module. Runs at startup ({@link PostConstruct}) and is also invoked periodically by
 * {@link rw.misic.parkingmanager.operations.service.scheduler.ParkingDefaultsHealthScheduler}
 * so accidentally deleted rows come back without a redeploy.
 *
 * <p>Idempotent: existing rows (by name / FK) are untouched so operator edits survive.
 * Soft-deleted rows are revived via native UPDATE — same pattern as the payment /
 * notification seeders.
 */
@Component
public class ParkingDefaultsSeeder {

    private static final Logger log = LoggerFactory.getLogger(ParkingDefaultsSeeder.class);

    /** One entry per canonical vehicle type. The list drives seeding + the periodic health check. */
    public static final List<VehicleTypeDefault> VEHICLE_TYPES = List.of(
            vt("moto_bicycle", "Moto",                    "amapikipiki asanzwe y'imitende 2",
                    svgMotorcycle("#1976d2", "M2")),
            vt("moto_tricle",  "Moto",                    "amapikipiki y'amapine 3",
                    svgMotorcycle("#0288d1", "M3")),
            vt("class_1",      "Imodoka nto",             "compact SUV, mini van, small pickup track",
                    svgCar("#2e7d32", "C1")),
            vt("class_2",      "Imodoka sisanzwe",        "full size SUV, mini bus, small utility van, full size pickup",
                    svgCar("#388e3c", "C2")),
            vt("class_3",      "Imodoka zikora akazi",    "bus, delivery track, walk-in track",
                    svgTruck("#f57c00", "C3")),
            vt("class_4",      "Imodoka zikora akazi nini","large track, large van, single axle van, single axle track",
                    svgTruck("#ef6c00", "C4")),
            vt("class_5",      "Imodoka nini cyane",      "transit city bus, double/multi axle van and track, small tractor",
                    svgBus("#5e35b1", "C5")),
            vt("class_6",      "Imodoka zidasanzwe",      "fire track, big tractor, tour bus, big utility track and vans",
                    svgSpecial("#c62828", "C6")),
            vt("class_7",      "Extra",                   "custom type",
                    svgExtra("#455a64", "C7"))
    );

    /** Tariff config per vehicle type. Keyed by VehicleType.name so lookups are stable. */
    public static final Map<String, Map<String, Object>> TARIFF_CONFIGS = Map.ofEntries(
            Map.entry("moto_bicycle", hourly(100)),
            Map.entry("moto_tricle",  hourly(100)),
            Map.entry("class_1",      hourly(200)),
            Map.entry("class_2",      hourly(200)),
            Map.entry("class_3",      hourly(300)),
            Map.entry("class_4",      hourly(500)),
            Map.entry("class_5",      hourly(1000)),
            Map.entry("class_6",      hourly(1000)),
            Map.entry("class_7",      hourlyRange(List.of(
                    rangeBand(0, 0, 1, 200),
                    rangeBand(1, 2, 3, 300),
                    rangeBand(3, 4, 5, 400))))
    );

    /** DAILY cap of 5 units — applies to every seeded tariff. */
    private static final Map<String, Object> CHARGE_CAP = linked(
            Map.entry("type", "DAILY"),
            Map.entry("maxChargeUnit", 5));

    private final VehicleTypeReadRepository vehicleTypeReadRepo;
    private final VehicleTypeWriteRepository vehicleTypeWriteRepo;
    private final TariffReadRepository tariffReadRepo;
    private final TariffWriteRepository tariffWriteRepo;
    private final ParkingDefaultsReadRepository defaultsReadRepo;
    private final ParkingDefaultsWriteRepository defaultsWriteRepo;
    private final JdbcTemplate jdbc;

    public ParkingDefaultsSeeder(VehicleTypeReadRepository vehicleTypeReadRepo,
                                 VehicleTypeWriteRepository vehicleTypeWriteRepo,
                                 TariffReadRepository tariffReadRepo,
                                 TariffWriteRepository tariffWriteRepo,
                                 ParkingDefaultsReadRepository defaultsReadRepo,
                                 ParkingDefaultsWriteRepository defaultsWriteRepo,
                                 @Qualifier("parkingManagerWriteDataSource") DataSource ds) {
        this.vehicleTypeReadRepo = vehicleTypeReadRepo;
        this.vehicleTypeWriteRepo = vehicleTypeWriteRepo;
        this.tariffReadRepo = tariffReadRepo;
        this.tariffWriteRepo = tariffWriteRepo;
        this.defaultsReadRepo = defaultsReadRepo;
        this.defaultsWriteRepo = defaultsWriteRepo;
        this.jdbc = new JdbcTemplate(ds);
    }

    @PostConstruct
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seed() {
        seedVehicleTypesAndTariffs();
        seedRuntimeDefaults();
    }

    /** Public so the health scheduler can invoke it on its own transaction boundary. */
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seedVehicleTypesAndTariffs() {
        int createdVt = 0, revivedVt = 0, skippedVt = 0;
        int createdTf = 0, skippedTf = 0;
        for (VehicleTypeDefault def : VEHICLE_TYPES) {
            VehicleType vt = vehicleTypeReadRepo.findByName(def.name()).orElse(null);
            if (vt == null) {
                if (reviveVehicleTypeIfSoftDeleted(def)) {
                    revivedVt++;
                    vt = vehicleTypeReadRepo.findByName(def.name()).orElse(null);
                } else {
                    vt = new VehicleType();
                    vt.setName(def.name());
                    vt.setAlias(def.alias());
                    vt.setDescription(def.description());
                    vt.setConfig(UtilSerializer.toJsonNode(iconConfig(def.iconDataUri())));
                    vt = vehicleTypeWriteRepo.save(vt);
                    createdVt++;
                    log.info("seeded vehicle type {}", def.name());
                }
            } else {
                skippedVt++;
                backfillIconIfMissing(def);
            }
            if (vt == null) continue;
            if (tariffReadRepo.findAllByVehicleType_Id(vt.getId()).isEmpty()) {
                Tariff t = new Tariff();
                t.setVehicleType(vt);
                t.setTariffConfig(UtilSerializer.toJsonNode(TARIFF_CONFIGS.get(def.name())));
                t.setChargeCapConfig(UtilSerializer.toJsonNode(CHARGE_CAP));
                tariffWriteRepo.save(t);
                createdTf++;
                log.info("seeded tariff for {}", def.name());
            } else {
                skippedTf++;
            }
        }
        log.info("vehicle type seeder: {} created, {} revived, {} present (out of {}); " +
                        "tariff seeder: {} created, {} present",
                createdVt, revivedVt, skippedVt, VEHICLE_TYPES.size(), createdTf, skippedTf);
    }

    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void seedRuntimeDefaults() {
        if (defaultsReadRepo.findByName(ParkingDefaults.SINGLETON_NAME).isPresent()) return;
        if (reviveDefaultsIfSoftDeleted()) return;
        ParkingDefaults row = new ParkingDefaults();
        row.setName(ParkingDefaults.SINGLETON_NAME);
        row.setVehicleTypeProvenance(VehicleTypeProvenance.UI_PROVIDED);
        row.setDefaultVehicleTypeName("class_1");
        defaultsWriteRepo.save(row);
        log.info("seeded parking_defaults singleton");
    }

    /* -------------------- soft-delete revival -------------------- */

    private boolean reviveVehicleTypeIfSoftDeleted(VehicleTypeDefault def) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM vehicle_types WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, def.name());
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE vehicle_types SET deleted_at = NULL, alias = ?, description = ?, " +
                        "config = ?, updated_date = NOW() WHERE name = ?",
                def.alias(), def.description(),
                UtilSerializer.toJsonString(iconConfig(def.iconDataUri())),
                def.name());
        log.info("revived soft-deleted vehicle type {}", def.name());
        return true;
    }

    /** Backfill icon on a live row when its config is null (older boot-ups before icons existed). */
    private void backfillIconIfMissing(VehicleTypeDefault def) {
        Integer updated = jdbc.update(
                "UPDATE vehicle_types SET config = ?, updated_date = NOW() " +
                        "WHERE name = ? AND deleted_at IS NULL " +
                        "AND (config IS NULL OR JSON_VALUE(config, '$.icon') IS NULL)",
                UtilSerializer.toJsonString(iconConfig(def.iconDataUri())), def.name());
        if (updated != null && updated > 0) {
            log.info("backfilled icon on existing vehicle type {}", def.name());
        }
    }

    private static Map<String, Object> iconConfig(String dataUri) {
        return linked(Map.entry("icon", dataUri));
    }

    private boolean reviveDefaultsIfSoftDeleted() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM parking_defaults WHERE name = ? AND deleted_at IS NOT NULL",
                Integer.class, ParkingDefaults.SINGLETON_NAME);
        if (count == null || count == 0) return false;
        jdbc.update("UPDATE parking_defaults SET deleted_at = NULL, " +
                        "vehicle_type_provenance = ?, default_vehicle_type_name = ?, updated_date = NOW() " +
                        "WHERE name = ?",
                VehicleTypeProvenance.UI_PROVIDED.name(), "class_1",
                ParkingDefaults.SINGLETON_NAME);
        log.info("revived soft-deleted parking_defaults singleton");
        return true;
    }

    /* -------------------- config builders -------------------- */

    /** ISO 4217 code baked into every seeded tariff. Mobile / receipts render this
     *  however they like (e.g. "RWF" -> "Rwf" or "FRw"). */
    private static final String DEFAULT_CURRENCY = "RWF";

    private static Map<String, Object> hourly(int fixedCharge) {
        return linked(
                Map.entry("chargeType", "HOURLY"),
                Map.entry("fixedCharge", String.valueOf(fixedCharge)),
                Map.entry("currency", DEFAULT_CURRENCY));
    }

    private static Map<String, Object> hourlyRange(List<Map<String, Object>> bands) {
        return linked(
                Map.entry("chargeType", "HOURLY_RANGE"),
                Map.entry("chargeRange", bands),
                Map.entry("currency", DEFAULT_CURRENCY));
    }

    private static Map<String, Object> rangeBand(int id, int start, int end, int charge) {
        return linked(
                Map.entry("id", id),
                Map.entry("start", start),
                Map.entry("end", end),
                Map.entry("charge", charge));
    }

    private static VehicleTypeDefault vt(String name, String alias, String description, String iconDataUri) {
        return new VehicleTypeDefault(name, alias, description, iconDataUri);
    }

    /* -------------------- SVG icon factory --------------------
     * Small 80x60 badges: coloured rounded background, a primitive vehicle silhouette,
     * and a two-char label. Stored as data:image/svg+xml;base64,… so mobile clients
     * can render them inline without a separate asset fetch.
     */

    private static String svgMotorcycle(String color, String label) {
        return dataUri("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 80 60' width='80' height='60'>" +
                "<rect width='80' height='60' rx='8' fill='" + color + "'/>" +
                "<circle cx='22' cy='40' r='7' fill='none' stroke='#fff' stroke-width='3'/>" +
                "<circle cx='58' cy='40' r='7' fill='none' stroke='#fff' stroke-width='3'/>" +
                "<path d='M26 38 L44 24 L54 24 L58 36' fill='none' stroke='#fff' stroke-width='3' stroke-linejoin='round'/>" +
                "<text x='40' y='58' text-anchor='middle' fill='#fff' font-size='9' font-family='sans-serif' font-weight='700'>" + label + "</text>" +
                "</svg>");
    }

    private static String svgCar(String color, String label) {
        return dataUri("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 80 60' width='80' height='60'>" +
                "<rect width='80' height='60' rx='8' fill='" + color + "'/>" +
                "<path d='M14 40 L20 28 L60 28 L66 40 L66 46 L14 46 Z' fill='#fff'/>" +
                "<rect x='24' y='30' width='12' height='10' fill='" + color + "'/>" +
                "<rect x='44' y='30' width='12' height='10' fill='" + color + "'/>" +
                "<circle cx='24' cy='48' r='4' fill='#263238'/>" +
                "<circle cx='56' cy='48' r='4' fill='#263238'/>" +
                "<text x='40' y='20' text-anchor='middle' fill='#fff' font-size='10' font-family='sans-serif' font-weight='700'>" + label + "</text>" +
                "</svg>");
    }

    private static String svgTruck(String color, String label) {
        return dataUri("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 80 60' width='80' height='60'>" +
                "<rect width='80' height='60' rx='8' fill='" + color + "'/>" +
                "<rect x='10' y='30' width='30' height='18' fill='#fff'/>" +
                "<path d='M40 30 L54 30 L62 38 L62 48 L40 48 Z' fill='#fff'/>" +
                "<rect x='44' y='34' width='12' height='8' fill='" + color + "'/>" +
                "<circle cx='22' cy='50' r='4' fill='#263238'/>" +
                "<circle cx='54' cy='50' r='4' fill='#263238'/>" +
                "<text x='40' y='22' text-anchor='middle' fill='#fff' font-size='10' font-family='sans-serif' font-weight='700'>" + label + "</text>" +
                "</svg>");
    }

    private static String svgBus(String color, String label) {
        return dataUri("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 80 60' width='80' height='60'>" +
                "<rect width='80' height='60' rx='8' fill='" + color + "'/>" +
                "<rect x='10' y='22' width='60' height='26' rx='3' fill='#fff'/>" +
                "<rect x='14' y='26' width='10' height='8' fill='" + color + "'/>" +
                "<rect x='26' y='26' width='10' height='8' fill='" + color + "'/>" +
                "<rect x='38' y='26' width='10' height='8' fill='" + color + "'/>" +
                "<rect x='50' y='26' width='10' height='8' fill='" + color + "'/>" +
                "<circle cx='22' cy='50' r='4' fill='#263238'/>" +
                "<circle cx='58' cy='50' r='4' fill='#263238'/>" +
                "<text x='40' y='18' text-anchor='middle' fill='#fff' font-size='9' font-family='sans-serif' font-weight='700'>" + label + "</text>" +
                "</svg>");
    }

    private static String svgSpecial(String color, String label) {
        return dataUri("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 80 60' width='80' height='60'>" +
                "<rect width='80' height='60' rx='8' fill='" + color + "'/>" +
                "<rect x='10' y='28' width='60' height='20' rx='2' fill='#fff'/>" +
                "<rect x='32' y='18' width='16' height='10' fill='#fff'/>" +
                "<circle cx='40' cy='16' r='3' fill='#ffeb3b'/>" +
                "<circle cx='22' cy='50' r='4' fill='#263238'/>" +
                "<circle cx='58' cy='50' r='4' fill='#263238'/>" +
                "<text x='40' y='42' text-anchor='middle' fill='" + color + "' font-size='10' font-family='sans-serif' font-weight='800'>" + label + "</text>" +
                "</svg>");
    }

    private static String svgExtra(String color, String label) {
        return dataUri("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 80 60' width='80' height='60'>" +
                "<rect width='80' height='60' rx='8' fill='" + color + "'/>" +
                "<text x='40' y='32' text-anchor='middle' fill='#fff' font-size='18' font-family='sans-serif' font-weight='800'>?</text>" +
                "<text x='40' y='50' text-anchor='middle' fill='#fff' font-size='10' font-family='sans-serif' font-weight='700'>" + label + "</text>" +
                "</svg>");
    }

    private static String dataUri(String svg) {
        return "data:image/svg+xml;base64," +
                Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
    }

    @SafeVarargs
    private static Map<String, Object> linked(Map.Entry<String, Object>... entries) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : entries) out.put(e.getKey(), e.getValue());
        return out;
    }

    public record VehicleTypeDefault(String name, String alias, String description, String iconDataUri) {}
}
