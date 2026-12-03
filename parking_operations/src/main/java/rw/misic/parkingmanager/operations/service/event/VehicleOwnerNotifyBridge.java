package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.notification_util.NotificationUtil;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.models.database.parking_manager.VehicleOwnerContact;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.VehicleOwnerContactReadRepository;
import tools.jackson.databind.JsonNode;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * On park-in and park-out (via {@link ParkInInitiatedEvent} / {@link ChargeCalculatedEvent}),
 * sends an SMS to the vehicle's owner using the volatile {@code vehicle_owner_contacts} cache.
 *
 * <p>Rules:
 * <ul>
 *   <li>If the cache has no row for this plate, we simply stop — the separate contact-fetch
 *       bridge is already firing to populate it for the next activity.</li>
 *   <li>First address wins. Only addresses whose {@code addressType} matches
 *       {@code parking-operations.contact.msisdn-address-type} are treated as SMS-eligible.</li>
 *   <li>The template name is composed as {@code <base>_<LANG>} — base from config, LANG uppercased
 *       from the address record (falling back to the configured {@code default-lang}).</li>
 *   <li>Each flow can be switched off independently via the feature flags on
 *       {@code parking-operations.contact.notify-on-park-in} / {@code -park-out}.</li>
 * </ul>
 */
@Component
public class VehicleOwnerNotifyBridge {

    private static final Logger log = LoggerFactory.getLogger(VehicleOwnerNotifyBridge.class);

    private final ParkingLogReadRepository parkingLogRepo;
    private final VehicleOwnerContactReadRepository contactRepo;
    private final NotificationUtil notifications;
    private final ParkingOperationsProperties props;

    public VehicleOwnerNotifyBridge(ParkingLogReadRepository parkingLogRepo,
                                    VehicleOwnerContactReadRepository contactRepo,
                                    NotificationUtil notifications,
                                    ParkingOperationsProperties props) {
        this.parkingLogRepo = parkingLogRepo;
        this.contactRepo = contactRepo;
        this.notifications = notifications;
        this.props = props;
    }

    @EventListener
    public void onParkIn(ParkInInitiatedEvent event) {
        if (!props.getContact().isNotifyOnParkIn()) {
            log.debug("ParkIn[{}]: owner notify disabled by config", event.parkingLogId());
            return;
        }
        notifyFor(event.parkingLogId(), props.getContact().getParkInTemplate(), "PARK_IN", null);
    }

    @EventListener
    public void onParkOut(ChargeCalculatedEvent event) {
        if (!props.getContact().isNotifyOnParkOut()) {
            log.debug("ParkOut[{}]: owner notify disabled by config", event.parkingLogId());
            return;
        }
        notifyFor(event.parkingLogId(), props.getContact().getParkOutTemplate(), "PARK_OUT",
                event.charges() == null ? null : event.charges().toPlainString());
    }

    private void notifyFor(String parkingLogId, String templateBase, String trigger, String amount) {
        ParkingLog pl = parkingLogRepo.findById(parkingLogId).orElse(null);
        if (pl == null || pl.getVehicleNumberPlate() == null) {
            log.debug("{}[{}]: log/plate missing — skipping owner notify", trigger, parkingLogId);
            return;
        }
        VehicleOwnerContact contact = contactRepo
                .findByVehicleNumberPlate(pl.getVehicleNumberPlate())
                .orElse(null);
        if (contact == null || contact.getAddresses() == null || !contact.getAddresses().isArray()
                || contact.getAddresses().isEmpty()) {
            log.info("{}[{}]: no contact cached for plate {} — skipping notify",
                    trigger, pl.getId(), pl.getVehicleNumberPlate());
            return;
        }

        // Rule: first address wins.
        JsonNode first = contact.getAddresses().get(0);
        String addressType = text(first, "addressType");
        String msisdnType = props.getContact().getMsisdnAddressType();
        if (addressType == null || msisdnType == null || !msisdnType.equalsIgnoreCase(addressType)) {
            log.info("{}[{}]: first address is {} (not SMS-eligible) — skipping notify",
                    trigger, pl.getId(), addressType);
            return;
        }
        String destination = text(first, "address");
        if (destination == null || destination.isBlank()) {
            log.info("{}[{}]: first address has no MSISDN — skipping notify", trigger, pl.getId());
            return;
        }

        String lang = text(first, "lang");
        if (lang == null || lang.isBlank()) lang = props.getContact().getDefaultLang();
        String templateName = templateBase + "_" + lang.toUpperCase(Locale.ROOT);

        Map<String, String> values = new LinkedHashMap<>();
        values.put("parkingLogId", pl.getId());
        values.put("plate",        pl.getVehicleNumberPlate());
        values.put("contactName",  nullSafe(text(first, "contactName")));
        values.put("time",         fmt(trigger.equals("PARK_IN") ? pl.getParkInTime() : pl.getParkOutTime()));
        if (amount != null) values.put("amount", amount);

        notifications.sendTemplated(templateName, destination,
                pl.getParkInSession() == null ? null : pl.getParkInSession().getUserId(), values);
        log.info("{}[{}]: dispatched SMS via template {} to {} (plate={}, lang={})",
                trigger, pl.getId(), templateName, mask(destination), pl.getVehicleNumberPlate(), lang);
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        JsonNode v = node.get(field);
        return v.isTextual() ? v.asString() : v.toString();
    }

    private static String fmt(Date d) {
        if (d == null) return "";
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        f.setTimeZone(TimeZone.getDefault());
        return f.format(d);
    }

    private static String nullSafe(String s) { return s == null ? "" : s; }

    /** Last four digits visible — enough to trace the record without logging the full MSISDN. */
    private static String mask(String msisdn) {
        if (msisdn == null || msisdn.length() < 4) return "***";
        return "***" + msisdn.substring(msisdn.length() - 4);
    }
}
