package com.manacommunity.iot.platform.sqs;

import java.time.Instant;

public record SqsEventEnvelope(
        String eventId,
        String eventType,
        String queueName,
        Instant occurredAt,
        String payloadJson
) {}
