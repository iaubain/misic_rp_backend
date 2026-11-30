package rw.misic.parkingmanager.identity.service.auth;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.identity.models.common.ValidateResponse;
import rw.misic.parkingmanager.integrations.misiclegacy.MisicLegacyAuthFacade;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyAuthResponse;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * HTTP Basic — {@code Authorization: Basic <base64(phoneNumber:pin)>}. Stateless:
 * decodes credentials, validates them against the upstream auth facade, no session
 * is created or looked up. Response only carries {@code isValid}; sessionId /
 * expiry fields stay null and are stripped from the JSON by {@code @JsonInclude(NON_NULL)}.
 */
@Component
public class BasicTokenValidator implements TokenValidator {

    public static final String TYPE = "Basic";

    private final MisicLegacyAuthFacade legacy;

    public BasicTokenValidator(MisicLegacyAuthFacade legacy) {
        this.legacy = legacy;
    }

    @Override
    public String supportedType() {
        return TYPE;
    }

    @Override
    public ValidateResponse validate(RequestBaseData ctx, String authorizationHeader, String deviceId) {
        String rawToken = trimScheme(authorizationHeader);

        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(rawToken), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw ApplicationException.unauthorized("INVALID_BASIC_TOKEN",
                    "basic token is not valid base64");
        }
        int colon = decoded.indexOf(':');
        if (colon <= 0 || colon == decoded.length() - 1) {
            throw ApplicationException.unauthorized("INVALID_BASIC_TOKEN",
                    "basic token must be base64(phoneNumber:pin)");
        }
        String phone = decoded.substring(0, colon);
        String pin = decoded.substring(colon + 1);

        MisicLegacyAuthResponse auth = legacy.authenticate(phone, pin);
        if (auth == null || auth.status() == null || !auth.status().isOk()) {
            throw ApplicationException.unauthorized("INVALID_CREDENTIALS",
                    "upstream rejected basic credentials");
        }
        return new ValidateResponse(true, null, null, null);
    }
}
