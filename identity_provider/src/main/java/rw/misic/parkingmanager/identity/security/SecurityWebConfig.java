package rw.misic.parkingmanager.identity.security;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the {@link TokenValidationInterceptor} globally. The interceptor only
 * fires on handler methods (or their declaring classes) carrying {@link RequiresValidToken},
 * so there's no exclude list to maintain — endpoints opt IN explicitly.
 */
@Configuration
public class SecurityWebConfig implements WebMvcConfigurer {

    private final TokenValidationInterceptor interceptor;

    public SecurityWebConfig(TokenValidationInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor);
    }
}
