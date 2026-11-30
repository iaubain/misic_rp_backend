package rw.misic.parkingmanager.integrations.common;

import feign.Logger;
import feign.Request;
import feign.codec.ErrorDecoder;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * Generic Feign setup shared by every integration in this module. New
 * integrations declare a {@code @FeignClient} interface with a {@code URI}
 * first-arg; timeouts and the error decoder apply uniformly.
 */
@Configuration
@EnableFeignClients(basePackages = "rw.misic.parkingmanager.integrations")
public class FeignClientsConfig {

    @Bean
    public Request.Options feignRequestOptions(IntegrationsProperties props) {
        return new Request.Options(
                props.getFeign().getConnectTimeoutMs(), TimeUnit.MILLISECONDS,
                props.getFeign().getReadTimeoutMs(), TimeUnit.MILLISECONDS,
                true
        );
    }

    @Bean
    public ErrorDecoder upstreamErrorDecoder() {
        return new UpstreamErrorDecoder();
    }

    @Bean
    public Logger.Level feignLogLevel() {
        return Logger.Level.BASIC;
    }
}
