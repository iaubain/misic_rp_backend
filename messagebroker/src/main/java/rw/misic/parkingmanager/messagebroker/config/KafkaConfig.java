package rw.misic.parkingmanager.messagebroker.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "messagebroker.kafka", name = "enabled", havingValue = "true")
public class KafkaConfig {
}
