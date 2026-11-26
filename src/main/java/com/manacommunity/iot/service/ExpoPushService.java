package com.manacommunity.iot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
public class ExpoPushService {

    public void sendToCommunity(Long communityId, String title, String body, Map<String, Object> data, String channelId) {
        log.info("Expo push notification to community {}: [{}] {} - payload={}", communityId, title, body, data);
    }
}
