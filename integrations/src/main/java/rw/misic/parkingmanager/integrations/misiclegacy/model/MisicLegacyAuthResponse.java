package rw.misic.parkingmanager.integrations.misiclegacy.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Shape of KVCSUsersManager's Authenticate response. Upstream misspells
 * phoneNumber as "phoneMumber" — the alias insulates our code from the typo
 * so future upstream fixes won't ripple through our codebase.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MisicLegacyAuthResponse(
        String id,
        String userName,
        String email,
        @JsonProperty("phoneNumber") @JsonAlias("phoneMumber")
        String phoneNumber,
        String password,
        String pin,
        String profileId,
        String creationDate,
        MisicLegacyStatus status
) {
}
