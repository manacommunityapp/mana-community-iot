package com.manacommunity.iot.platform.sqs;

public interface SqsMessageHandler {
    String queueName();
    void handle(SqsEventEnvelope envelope) throws Exception;
}
