package rw.misic.parkingmanager.integrations.misiclegacy.model;

public record MisicLegacyStatus(Integer code, String desc) {

    public boolean isOk() {
        return code != null && code == 100;
    }

    public boolean needsUpgrade() {
        return code != null && code == 401;
    }
}
