package com.manacommunity.iot.platform.sqs;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.sqs")
public class SqsProperties {
    private boolean enabled = false;
    private Queues queues = new Queues();

    @Data
    public static class Queues {
        private String iotAlerts = "mana-iot-alerts";
    }
}
