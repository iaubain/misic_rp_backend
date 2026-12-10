package rw.misic.parkingmanager.marketplace_util;

/**
 * Lightweight result of the "is there a newer version of this app?" lookup — carried on the
 * authenticate response so the mobile can start a background download without an extra round
 * trip. Null when the request didn't carry app-identity fields or no release matches.
 *
 * <p>{@code requireUpdate} is the single flag the mobile keys on for auto-downloading: it is
 * {@code true} when the user MUST upgrade before continuing (same meaning as the
 * {@code forceUpdate} field returned by {@code GET /application/checkUpdate}).
 */
public record AppUpdateInfo(
        boolean requireUpdate,
        boolean isBehind,
        boolean forceUpdate,
        String  downloadUrl,
        int     latestVersionCode,
        String  appName,
        String  packageName,
        String  countryCode
) {
}
