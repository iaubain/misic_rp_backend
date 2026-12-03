package rw.misic.parkingmanager.payment.models.common.form;

/** Generators for {@code source=AUTO} form fields. */
public enum AutoGenerator {
    UUID,
    NOW_ISO,
    NOW_EPOCH_SECONDS,
    /** {@code yyyy-MM-dd HH:mm:ss} in JVM local TZ — shape the KVCS legacy manual-payment API expects. */
    NOW_UPSTREAM_DATETIME
}
