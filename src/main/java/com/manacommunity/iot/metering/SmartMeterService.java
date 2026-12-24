package com.manacommunity.iot.metering;

import com.manacommunity.iot.metering.dto.MeteringDtos.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface SmartMeterService {

    /** Who a meter belongs to, for access checks. */
    record MeterScope(Long communityId, String unitNumber, String blockName) {}

    MeterScope getMeterScope(Long meterId);

    MeterScope getMeterScopeBySerial(String meterSerialNumber);
    SmartMeterDto registerMeter(RegisterMeterRequest request);
    IngestTelemetryResult ingestTelemetry(IngestTelemetryRequest request);
    List<IngestTelemetryResult> ingestBatch(ModbusTelemetryBatchRequest request);
    List<SmartMeterDto> getMetersForCommunity(Long communityId);
    Page<MeterTelemetryReading> getReadingsForMeter(Long meterId, Pageable pageable);
    MeterBillingCycleDto closeMonthlyBillingCycle(Long meterId, String billingMonth);
    List<MeterBillingCycleDto> syncMonthlyBillingToCfbos(Long communityId, String billingMonth);
}
