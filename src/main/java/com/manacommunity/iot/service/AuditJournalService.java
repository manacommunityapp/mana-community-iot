package com.manacommunity.iot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class AuditJournalService {

    public void recordSecurity(String action, Long actorId, String ipAddress, Object details) {
        log.info("Audit security event: action={}, actorId={}, ipAddress={}, details={}", action, actorId, ipAddress, details);
    }
}
