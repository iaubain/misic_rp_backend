package rw.misic.parkingmanager.integrations.misiclegacy.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyAuthRequest;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyAuthResponse;

import java.net.URI;

/**
 * Feign client for KVCSUsersManager's Authenticate endpoint.
 * The {@code url} on {@code @FeignClient} is a placeholder — the full URL is
 * passed per call as the first {@code URI} argument, which Spring Cloud OpenFeign
 * uses to override the client's base URL.
 */
@FeignClient(name = "upstream-auth", url = "http://placeholder")
public interface MisicLegacyAuthClient {

    @PostMapping(
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    MisicLegacyAuthResponse authenticate(
            URI endpoint,
            @RequestHeader("cmd") String cmd,
            @RequestBody MisicLegacyAuthRequest body
    );
}
