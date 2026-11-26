package com.manacommunity.iot.communitymeter;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface CommunitySmartMeterService {

    List<CommunitySmartMeter> getMeters(Long communityId, String flat, String type);
    CommunitySmartMeter getMeter(Long communityId, Long id);
    CommunitySmartMeter createMeter(Long communityId, SmartMeterRequest request);

    List<MeterReading> getReadings(Long communityId, Long meterId, LocalDate from, LocalDate to);
    MeterReading addReading(Long communityId, Long meterId, MeterReadingRequest request);

    List<MeterReading> getAlerts(Long communityId);
    Map<String, Object> getCommunityUsage(Long communityId, String type, Integer month, Integer year);
}
