package rw.misic.parkingmanager.utilities.event;

/**
 * Constants for {@link DomainEvent} extension keys. Not enforced at compile time — callers
 * that set extensions use these to avoid typos; consumers read with the same keys. Keep the
 * list short and documented; add here before adding anywhere else.
 */
public final class DomainEvents {

    private DomainEvents() {
    }

    /** De-dupe hint for stateful consumers. If present, consumers should prefer it over {@code id}. */
    public static final String EXT_IDEMPOTENCY_KEY = "idempotencyKey";

    /** Multi-tenant partitioning. */
    public static final String EXT_TENANT_ID = "tenantId";

    /** Priority hint (free-form string — the producing module decides the enum: HIGH, NORMAL, LOW…). */
    public static final String EXT_PRIORITY = "priority";

    /** Time-to-live hint, in seconds since emission (string to allow units later: "86400s", "1h"). */
    public static final String EXT_TTL = "ttl";
}
