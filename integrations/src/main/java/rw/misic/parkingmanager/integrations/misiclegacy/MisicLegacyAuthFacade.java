package rw.misic.parkingmanager.integrations.misiclegacy;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.integrations.misiclegacy.client.MisicLegacyAuthClient;
import rw.misic.parkingmanager.integrations.misiclegacy.client.MisicLegacyFieldAgentClient;
import rw.misic.parkingmanager.integrations.misiclegacy.config.MisicLegacyProperties;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyAuthRequest;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyAuthResponse;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyFieldAgentResponse;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.net.URI;

/**
 * Facade over the MISIC legacy auth stack — intentionally NOT a web endpoint.
 * Consumers (e.g. identity_provider) call its methods to obtain raw upstream
 * responses; orchestration / policy / session creation stays in the consumer.
 */
@Service
public class MisicLegacyAuthFacade {

    private final MisicLegacyAuthClient authClient;
    private final MisicLegacyFieldAgentClient fieldAgentClient;
    private final MisicLegacyProperties props;

    public MisicLegacyAuthFacade(
            MisicLegacyAuthClient authClient,
            MisicLegacyFieldAgentClient fieldAgentClient,
            MisicLegacyProperties props
    ) {
        this.authClient = authClient;
        this.fieldAgentClient = fieldAgentClient;
        this.props = props;
    }

    public MisicLegacyAuthResponse authenticate(String phoneNumber, String pin) {
        requireConfigured();
        return authClient.authenticate(
                URI.create(props.getAuthenticateUrl()),
                "LOGIN",
                new MisicLegacyAuthRequest(phoneNumber, pin)
        );
    }

    public MisicLegacyFieldAgentResponse lookupFieldAgent(String msisdn) {
        requireConfigured();
        return fieldAgentClient.lookup(
                URI.create(props.getFieldAgentUrlTemplate().formatted(msisdn))
        );
    }

    private void requireConfigured() {
        if (empty(props.getAuthenticateUrl()) || empty(props.getFieldAgentUrlTemplate())) {
            throw new ApplicationException(
                    503,
                    "INTEGRATIONS_MISICLEGACY_NOT_CONFIGURED",
                    "set INTEGRATIONS_MISICLEGACY_AUTHENTICATE_URL and INTEGRATIONS_MISICLEGACY_FIELD_AGENT_URL_TEMPLATE"
            );
        }
    }

    private static boolean empty(String s) {
        return s == null || s.isBlank();
    }
}
