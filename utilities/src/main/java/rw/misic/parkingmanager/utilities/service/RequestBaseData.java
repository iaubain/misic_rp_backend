package rw.misic.parkingmanager.utilities.service;

import java.util.Map;

public record RequestBaseData(
        String authorization,
        String serviceAuthorization,
        String channel,
        String appVersion,
        String apiVersion
) {

    public static RequestBaseData empty() {
        return new RequestBaseData(null, null, null, null, null);
    }

    public static RequestBaseData fromHeaders(Map<String, String> headers) {
        if (headers == null) return empty();
        return new RequestBaseData(
                headerOf(headers, "authorization"),
                headerOf(headers, "x-service-authorization"),
                headerOf(headers, "x-channel"),
                headerOf(headers, "x-app-version"),
                headerOf(headers, "x-api-version")
        );
    }

    private static String headerOf(Map<String, String> headers, String key) {
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }
}
