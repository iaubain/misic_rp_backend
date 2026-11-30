package rw.misic.parkingmanager.identity.models.common;

/**
 * Typed snapshot of the agent's profile, captured at session-creation time.
 * Serialized to JsonNode and stored in {@code UserSession.profile}.
 */
public record ProfileSnapshot(String id, String msisdn, String names) {
}
