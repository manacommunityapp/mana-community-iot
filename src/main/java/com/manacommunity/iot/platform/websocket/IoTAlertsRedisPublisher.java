package com.manacommunity.iot.platform.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class IoTAlertsRedisPublisher {

    private final SimpMessagingTemplate localMessagingTemplate;

    public IoTAlertsRedisPublisher(@Autowired(required = false) SimpMessagingTemplate localMessagingTemplate) {
        this.localMessagingTemplate = localMessagingTemplate;
    }

    public void publishAlert(Long communityId, Object payload) {
        if (localMessagingTemplate != null && communityId != null) {
            localMessagingTemplate.convertAndSend("/topic/community/" + communityId + "/iot-feed", payload);
        }
    }
}
