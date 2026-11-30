package rw.misic.parkingmanager.messagebroker.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "messagebroker")
@Getter
@Setter
public class MessageBrokerProperties {

    private Kafka kafka = new Kafka();

    @Getter
    @Setter
    public static class Kafka {
        private boolean enabled = false;
    }
}
