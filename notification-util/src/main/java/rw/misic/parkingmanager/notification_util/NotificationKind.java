package rw.misic.parkingmanager.notification_util;

/**
 * Kinds of notification destinations supported by the pipeline. Templates can target
 * one or more of these; each enabled {@code NotificationProvider} in the DB maps to
 * exactly one kind. Round-robin selection is per-kind — FCM configs cycle only among
 * FCM configs, SMTPs only among SMTPs, etc.
 */
public enum NotificationKind {
    EMAIL,
    FIREBASE,
    KAFKA,
    /** SMS delivered through the integrations module via the {@code misic-send-sms} template. */
    SMS
}
