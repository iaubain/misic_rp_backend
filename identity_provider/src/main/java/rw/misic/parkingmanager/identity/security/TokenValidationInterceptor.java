package rw.misic.parkingmanager.identity.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import rw.misic.parkingmanager.identity.models.common.ValidateResponse;
import rw.misic.parkingmanager.identity.service.common.AuthenticationService;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.Collections;

/**
 * Enforces {@link RequiresValidToken} on controller methods. Scheme is derived
 * from the {@code Authorization} header's first token ("Bearer", "Basic", …),
 * dispatched via {@link AuthenticationService#validate} which picks the right
 * {@code TokenValidator}. On success the sessionId is exposed to downstream code
 * via request attributes for services that want to pull it without re-parsing.
 */
@Component
public class TokenValidationInterceptor implements HandlerInterceptor {

    public static final String ATTR_SESSION_ID = "pm.auth.sessionId";
    public static final String ATTR_USER_ID = "pm.auth.userId";

    private static final Logger log = LoggerFactory.getLogger(TokenValidationInterceptor.class);

    private final AuthenticationService authService;

    // @Lazy breaks the SecurityWebConfig → interceptor → AuthenticationService → MisicLegacyAuthFacade
    // → (Feign/MVC autoconfig) → SecurityWebConfig cycle that Spring 6/Boot 4 refuses by default.
    public TokenValidationInterceptor(@Lazy AuthenticationService authService) {
        this.authService = authService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod hm)) return true;

        RequiresValidToken anno = AnnotationUtils.findAnnotation(hm.getMethod(), RequiresValidToken.class);
        if (anno == null) {
            anno = AnnotationUtils.findAnnotation(hm.getBeanType(), RequiresValidToken.class);
        }
        if (anno == null) return true;

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || authHeader.isBlank()) {
            throw ApplicationException.unauthorized("AUTHORIZATION_HEADER_MISSING",
                    "Authorization header is required");
        }
        int sp = authHeader.indexOf(' ');
        if (sp <= 0) {
            throw ApplicationException.unauthorized("AUTHORIZATION_SCHEME_UNSUPPORTED",
                    "Authorization header does not start with a scheme");
        }
        String scheme = authHeader.substring(0, sp);
        String deviceId = request.getHeader("X-Device-Id");

        RequestBaseData ctx = RequestBaseData.fromHeaders(Collections.emptyMap());
        ValidateResponse result = authService.validate(ctx, authHeader, scheme, deviceId);

        request.setAttribute(ATTR_SESSION_ID, result.sessionId());
        log.debug("{} {} authorised — sessionId={}",
                request.getMethod(), request.getRequestURI(), result.sessionId());
        return true;
    }
}
