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
            vt("moto_bicycle", "Moto",                    "amapikipiki asanzwe y'imitende 2"),
            vt("moto_tricle",  "Moto",                    "amapikipiki y'amapine 3"),
            vt("class_1",      "Imodoka nto",             "compact SUV, mini van, small pickup track"),
            vt("class_2",      "Imodoka sisanzwe",        "full size SUV, mini bus, small utility van, full size pickup"),
            vt("class_3",      "Imodoka zikora akazi",    "bus, delivery track, walk-in track"),
            vt("class_4",      "Imodoka zikora akazi nini","large track, large van, single axle van, single axle track"),
            vt("class_5",      "Imodoka nini cyane",      "transit city bus, double/multi axle van and track, small tractor"),
            vt("class_6",      "Imodoka zidasanzwe",      "fire track, big tractor, tour bus, big utility track and vans"),
            vt("class_7",      "Extra",                   "custom type")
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
                    vt = vehicleTypeWriteRepo.save(vt);
                    createdVt++;
                    log.info("seeded vehicle type {}", def.name());
                }
            } else {
                skippedVt++;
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
                        "updated_date = NOW() WHERE name = ?",
                def.alias(), def.description(), def.name());
        log.info("revived soft-deleted vehicle type {}", def.name());
        return true;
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

    private static Map<String, Object> hourly(int fixedCharge) {
        return linked(
                Map.entry("chargeType", "HOURLY"),
                Map.entry("fixedCharge", String.valueOf(fixedCharge)));
    }

    private static Map<String, Object> hourlyRange(List<Map<String, Object>> bands) {
        return linked(
                Map.entry("chargeType", "HOURLY_RANGE"),
                Map.entry("chargeRange", bands));
    }

    private static Map<String, Object> rangeBand(int id, int start, int end, int charge) {
        return linked(
                Map.entry("id", id),
                Map.entry("start", start),
                Map.entry("end", end),
                Map.entry("charge", charge));
    }

    private static VehicleTypeDefault vt(String name, String alias, String description) {
        return new VehicleTypeDefault(name, alias, description);
    }

    @SafeVarargs
    private static Map<String, Object> linked(Map.Entry<String, Object>... entries) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : entries) out.put(e.getKey(), e.getValue());
        return out;
    }

    public record VehicleTypeDefault(String name, String alias, String description) {}
}
