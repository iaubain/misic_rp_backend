package rw.misic.parkingmanager.identity.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marker annotation: any controller method (or whole class) tagged with this requires
 * a valid token before the handler is invoked.
 *
 * <p>The {@code TokenValidationInterceptor} reads the Authorization header, detects the
 * scheme ("Bearer", "Basic", …), picks the matching {@code TokenValidator}, and delegates
 * to {@code AuthenticationService.validate}. On failure the interceptor throws an
 * {@code ApplicationException} which {@code GlobalExceptionHandler} converts to a 401.
 *
 * <p>Endpoints that are intentionally public (e.g. {@code /authenticate}, {@code /refresh},
 * {@code /validateToken}, swagger) simply don't carry the annotation.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresValidToken {
}
