package com.manacommunity.iot.metering;

import com.manacommunity.iot.metering.SmartMeterService.MeterScope;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.manacommunity.common.user.security.UserPrincipal;
import com.manacommunity.iot.security.IotAccessGuard;
import com.manacommunity.iot.metering.dto.MeteringDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping({"/api/v1/iot/metering", "/api/v1/iot/meters", "/api/iot/meters"})
@RequiredArgsConstructor
public class SmartMeterController {

    private final SmartMeterService meterService;

    @PostMapping("/meters/register")
    public ResponseEntity<SmartMeterDto> registerMeter(
            @Valid @RequestBody RegisterMeterRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.resolveCommunityId(principal, request.getCommunityId());
        return ResponseEntity.ok(meterService.registerMeter(request));
    }

    @PostMapping("/telemetry/ingest")
    public ResponseEntity<IngestTelemetryResult> ingestTelemetry(
            @Valid @RequestBody IngestTelemetryRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        assertMeterSerialInCommunity(principal, request.getMeterSerialNumber());
        return ResponseEntity.ok(meterService.ingestTelemetry(request));
    }

    @PostMapping("/telemetry/modbus-batch")
    public ResponseEntity<List<IngestTelemetryResult>> ingestModbusBatch(
            @Valid @RequestBody ModbusTelemetryBatchRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        if (request.getReadings() != null) {
            // Check the whole batch first so a foreign meter cannot leave it half applied.
            request.getReadings().forEach(r -> assertMeterSerialInCommunity(principal, r.getMeterSerialNumber()));
        }
        return ResponseEntity.ok(meterService.ingestBatch(request));
    }

    @GetMapping("/community/{communityId}")
    public ResponseEntity<List<SmartMeterDto>> getCommunityMeters(
            @PathVariable Long communityId,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.resolveCommunityId(principal, communityId);
        return ResponseEntity.ok(meterService.getMetersForCommunity(communityId));
    }

    @GetMapping("/readings/{meterId}")
    public ResponseEntity<Page<MeterTelemetryReading>> getReadings(
            @PathVariable Long meterId,
            @AuthenticationPrincipal UserPrincipal principal,
            Pageable pageable) {
        MeterScope scope = meterService.getMeterScope(meterId);
        IotAccessGuard.assertSameCommunity(principal, scope.communityId(), "meter");
        IotAccessGuard.assertManagerOrOwnUnit(principal, scope.unitNumber(), scope.blockName());
        return ResponseEntity.ok(meterService.getReadingsForMeter(meterId, pageable));
    }

    @PostMapping("/billing/{meterId}/close-month")
    public ResponseEntity<MeterBillingCycleDto> closeMonth(
            @PathVariable Long meterId,
            @RequestParam String billingMonth,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.assertSameCommunity(principal, meterService.getMeterScope(meterId).communityId(), "meter");
        return ResponseEntity.ok(meterService.closeMonthlyBillingCycle(meterId, billingMonth));
    }

    @PostMapping("/billing/cfbos-sync/{communityId}")
    public ResponseEntity<List<MeterBillingCycleDto>> syncToCfbos(
            @PathVariable Long communityId,
            @RequestParam String billingMonth,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.resolveCommunityId(principal, communityId);
        return ResponseEntity.ok(meterService.syncMonthlyBillingToCfbos(communityId, billingMonth));
    }

    private void assertMeterSerialInCommunity(UserPrincipal principal, String serialNumber) {
        IotAccessGuard.assertSameCommunity(
                principal, meterService.getMeterScopeBySerial(serialNumber).communityId(), "meter");
    }
}
