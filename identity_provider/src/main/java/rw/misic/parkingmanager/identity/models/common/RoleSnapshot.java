package rw.misic.parkingmanager.identity.models.common;

/**
 * Typed snapshot of the agent's role at session-creation time. Immutable per
 * session — role changes require logout + re-authentication to take effect.
 */
public record RoleSnapshot(String id, String name) {
}
