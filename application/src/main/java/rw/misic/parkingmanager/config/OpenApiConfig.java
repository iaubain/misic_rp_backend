package rw.misic.parkingmanager.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI parkingManagerOpenAPI(
            @Value("${info.app.name:ParkingManager}") String name,
            @Value("${info.app.version:0.0.1-SNAPSHOT}") String version,
            @Value("${info.app.description:}") String description
    ) {
        return new OpenAPI().info(
                new Info()
                        .title(name)
                        .version(version)
                        .description(description)
        );
    }
}
