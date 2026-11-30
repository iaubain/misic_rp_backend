package rw.misic.parkingmanager.identity.models.common;

/**
 * Preserves the mobile-client-friendly {@code {code, desc}} shape used by the
 * legacy backend (100 = success, 101 = bad creds, 401 = forced upgrade, …).
 */
public record StatusBlock(int code, String desc) {

    public static StatusBlock success() {
        return new StatusBlock(100, "Success");
    }
}
