package rw.misic.parkingmanager.identity.models.common;

/**
 * Typed snapshot of the agent's zone / location / supervisor at session-creation time.
 * Serialized to JsonNode and stored in {@code UserSession.deployment}.
 */
public record DeploymentSnapshot(ZoneRef zone, LocationRef location, SupervisorRef supervisor) {

    public record ZoneRef(Integer id, String name) {
    }

    public record LocationRef(String id, String name) {
    }

    public record SupervisorRef(Integer id, String msisdn, String names) {
    }
}
