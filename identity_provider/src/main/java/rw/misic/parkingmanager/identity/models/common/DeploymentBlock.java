package rw.misic.parkingmanager.identity.models.common;

public record DeploymentBlock(ZoneRef zone, LocationRef location) {

    public record ZoneRef(Integer id, String name) {
    }

    public record LocationRef(String id, String name) {
    }
}
