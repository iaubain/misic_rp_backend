package rw.misic.parkingmanager.integrations.misiclegacy.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Shape of KVCSUsersManagerV3's newFieldAgentByMsisdn response. {@code fname}
 * (lowercase, no capital 'N') is upstream's spelling — the alias lets us use
 * the camelCase {@code fName} everywhere else.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MisicLegacyFieldAgentResponse(
        Integer agentZoneId,
        String agentZoneName,
        @JsonProperty("fname") String fName,
        String locationId,
        String locationName,
        String otherNames,
        String phoneNumber,
        Integer roleId,
        String roleName,
        Integer supervisorId,
        String supervisorMsisdn,
        String supervisorNames,
        Integer userId
) {
}
