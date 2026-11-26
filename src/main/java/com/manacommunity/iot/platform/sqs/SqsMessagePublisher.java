package com.manacommunity.iot.platform.sqs;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class SqsMessagePublisher {

    public void publishAfterCommit(String queueName, String eventType, Object payload, Runnable localFallback) {
        if (localFallback != null) {
            try {
                localFallback.run();
            } catch (Exception e) {
                log.error("Local fallback execution error: {}", e.getMessage(), e);
            }
        }
    }
}
