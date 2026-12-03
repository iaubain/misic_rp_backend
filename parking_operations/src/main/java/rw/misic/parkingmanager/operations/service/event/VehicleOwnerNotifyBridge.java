package rw.misic.parkingmanager.operations.service.event;

import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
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
 * Best-effort SMS to the vehicle owner on park-in and park-out. The entire path is
 * wrapped in a swallowing try/catch — notifications are a soft side-effect and must
 * never break the park-in/out flow.
 *
 * <p>Template resolution: {@code <LANG>_<BASE>}. Base comes from
 * {@code parking-operations.contact.park-in-template} /{@code park-out-template};
 * LANG is uppercased from the contact row's {@code lang} field, defaulting to
 * {@code parking-operations.contact.default-lang}. Example: {@code RW_CAR_IN_ACTION}.
 *
 * <p>The templateValues map supplies the dotted-path placeholders directly
 * (e.g. {@code session.deployment.zone.name}) — the notification renderer just does
 * string-replace, so the dots are part of the key, not a lookup path.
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

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerReadTransactionManager")
    public void onParkIn(ParkInInitiatedEvent event) {
        safelyNotify(event.parkingLogId(), props.getContact().getParkInTemplate(), "PARK_IN",
                props.getContact().isNotifyOnParkIn(), null);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerReadTransactionManager")
    public void onParkOut(ChargeCalculatedEvent event) {
        safelyNotify(event.parkingLogId(), props.getContact().getParkOutTemplate(), "PARK_OUT",
                props.getContact().isNotifyOnParkOut(),
                event.charges() == null ? null : event.charges().toPlainString());
    }

    /** Swallow everything — notifications are not a business-flow deal breaker. */
    private void safelyNotify(String parkingLogId, String templateBase, String trigger,
                              boolean enabled, String amount) {
        try {
            if (!enabled) {
                log.debug("{}[{}]: owner notify disabled by config", trigger, parkingLogId);
                return;
            }
            notifyFor(parkingLogId, templateBase, trigger, amount);
        } catch (Exception ex) {
            log.warn("{}[{}]: owner notify failed softly: {}", trigger, parkingLogId, ex.getMessage());
        }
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
        String templateName = lang.toUpperCase(Locale.ROOT) + "_" + templateBase;

        Map<String, String> values = new LinkedHashMap<>();
        values.put("contactName",  nullSafe(text(first, "contactName")));
        values.put("numberPlate",  pl.getVehicleNumberPlate());
        values.put("parkInTime",   fmt(pl.getParkInTime()));
        values.put("parkOutTime",  fmt(pl.getParkOutTime()));
        if (amount != null) values.put("amount", amount);
        putSessionValues(values, pl.getParkInSession());

        String userId = pl.getParkInSession() == null ? null : pl.getParkInSession().getUserId();
        notifications.sendTemplated(templateName, destination, userId, values);
        log.info("{}[{}]: dispatched SMS via template {} to {} (plate={}, lang={})",
                trigger, pl.getId(), templateName, mask(destination), pl.getVehicleNumberPlate(), lang);
    }

    /**
     * Flatten the relevant session JSON fields into dotted-path keys that the SMS templates
     * reference as-is ({@code session.deployment.zone.name}, {@code session.profile.msisdn}).
     * Backend-side {@code profile.phoneNumber} is exposed as {@code session.profile.msisdn}
     * because that's the name the business templates use.
     */
    private static void putSessionValues(Map<String, String> values, UserSession session) {
        values.put("session.deployment.zone.name", "");
        values.put("session.profile.msisdn", "");
        if (session == null) return;
        Hibernate.initialize(session); // we may be reading a lazy proxy — materialise it first
        JsonNode deployment = session.getDeployment();
        if (deployment != null) {
            JsonNode name = deployment.path("zone").path("name");
            if (name != null && name.isValueNode() && !name.isNull()) {
                values.put("session.deployment.zone.name", name.asString());
            }
        }
        JsonNode profile = session.getProfile();
        if (profile != null) {
            JsonNode msisdn = profile.path("msisdn");
            if (msisdn.isMissingNode() || msisdn.isNull() || !msisdn.isValueNode()) {
                msisdn = profile.path("phoneNumber"); // backend naming
            }
            if (msisdn != null && msisdn.isValueNode() && !msisdn.isNull()) {
                values.put("session.profile.msisdn", msisdn.asString());
            }
        }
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
