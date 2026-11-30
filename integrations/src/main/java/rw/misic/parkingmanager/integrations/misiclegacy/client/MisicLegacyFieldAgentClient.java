package rw.misic.parkingmanager.integrations.misiclegacy.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyFieldAgentResponse;

import java.net.URI;

/**
 * Feign client for KVCSUsersManagerV3's newFieldAgentByMsisdn endpoint.
 * MSISDN is already baked into the URI by the caller via
 * {@code props.getFieldAgentUrlTemplate().formatted(msisdn)} — no path variables
 * here, keeps this client reusable for any "whole URL in, body out" shape.
 */
@FeignClient(name = "upstream-field-agent", url = "http://placeholder")
public interface MisicLegacyFieldAgentClient {

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    MisicLegacyFieldAgentResponse lookup(URI endpoint);
}
