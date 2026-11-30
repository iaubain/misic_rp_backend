package rw.misic.parkingmanager.cache.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "cache.distributed", name = "enabled", havingValue = "true")
public class DistributedCacheConfig {
}
