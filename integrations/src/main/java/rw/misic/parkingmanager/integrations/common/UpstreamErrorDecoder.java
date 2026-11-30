package rw.misic.parkingmanager.integrations.common;

import feign.Response;
import feign.codec.ErrorDecoder;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

/**
 * Translates every non-2xx response from an upstream Feign client into our
 * {@link ApplicationException} so {@code GlobalExceptionHandler} can return it
 * as a standard {@code ApiResponse.error(...)} envelope.
 *
 * Mapping follows the mobile spec: 404/500 become a "systems unreachable" error
 * (they're the common flavour of a dead upstream); other non-2xx map to a
 * generic upstream error with the HTTP code preserved for operators.
 */
public class UpstreamErrorDecoder implements ErrorDecoder {

    @Override
    public Exception decode(String methodKey, Response response) {
        int status = response.status();
        if (status == 404 || status == 500) {
            return new ApplicationException(
                    502,
                    "UPSTREAM_SYSTEMS_UNREACHABLE",
                    "upstream systems could not communicate (" + status + ")"
            );
        }
        if (status == 401 || status == 403) {
            return new ApplicationException(
                    502,
                    "UPSTREAM_AUTH_REJECTED",
                    "upstream rejected our call with " + status
            );
        }
        return new ApplicationException(
                502,
                "UPSTREAM_ERROR",
                "upstream returned HTTP " + status + " for " + methodKey
        );
    }
}
