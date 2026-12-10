package rw.misic.parkingmanager.marketplace_util;

/**
 * Slim cross-module hook into the marketplace resolver. Implemented by the marketplace module;
 * consumed by identity (auth response enrichment) and anyone else that needs to answer
 * "does this device have the latest build?" without going through the HTTP endpoint.
 *
 * <p>Return {@code null} when the input doesn't carry enough context (missing appName /
 * packageName / countryCode / versionCode) so callers can treat "no info" the same as
 * "no update".
 */
public interface AppUpdateResolver {

    AppUpdateInfo resolve(String appName,
                          String packageName,
                          String countryCode,
                          Integer versionCode,
                          String deviceSerialNumber);
}
