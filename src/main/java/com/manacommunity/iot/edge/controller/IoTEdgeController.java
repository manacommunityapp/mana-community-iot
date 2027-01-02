package com.manacommunity.iot.edge.controller;

import com.manacommunity.common.user.security.UserPrincipal;
import com.manacommunity.iot.edge.entity.EdgeGatewayDevice;
import com.manacommunity.iot.edge.entity.PrepaidMeterAccount;
import com.manacommunity.iot.edge.repository.EdgeGatewayDeviceRepository;
import com.manacommunity.iot.edge.repository.PrepaidMeterAccountRepository;
import com.manacommunity.iot.edge.service.BarrierAccessService;
import com.manacommunity.iot.edge.service.DeviceHeartbeatService;
import com.manacommunity.iot.edge.service.PrepaidMeterDeductionService;
import com.manacommunity.iot.security.IotAccessGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/api/iot-edge", "/api/v1/iot-edge"})
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
@Validated
public class IoTEdgeController {

    private final DeviceHeartbeatService heartbeatService;
    private final PrepaidMeterDeductionService meterService;
    private final BarrierAccessService barrierService;
    private final EdgeGatewayDeviceRepository deviceRepository;
    private final PrepaidMeterAccountRepository meterAccountRepository;

    @PostMapping("/heartbeat")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM','GATE_DEVICE')")
    public ResponseEntity<Map<String, String>> receiveHeartbeat(@RequestBody HeartbeatRequest request) {
        heartbeatService.processHeartbeat(request.serialNumber(), request.latencyMs(),
                request.cpuPct(), request.memoryPct(), request.uptimeSeconds(),
                request.firmwareVersion(), request.signalStrength());
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    @PostMapping("/heartbeat/sweep")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<DeviceHeartbeatService.SweepResult> runOfflineSweep() {
        return ResponseEntity.ok(heartbeatService.runOfflineDetectionSweep());
    }

    @GetMapping("/devices/{communityId}/health")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<DeviceHeartbeatService.DeviceHealthSummary> getDeviceHealth(
            @PathVariable Long communityId,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, communityId, "edge devices");
        return ResponseEntity.ok(heartbeatService.getHealthSummary(communityId));
    }

    @GetMapping("/devices/{communityId}")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<List<EdgeGatewayDevice>> getDevices(
            @PathVariable Long communityId,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, communityId, "edge devices");
        return ResponseEntity.ok(deviceRepository.findByCommunityId(communityId));
    }

    @PostMapping("/devices")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<EdgeGatewayDevice> registerDevice(
            @RequestBody EdgeGatewayDevice device,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.resolveCommunityId(principal, device.getCommunityId());
        device.setCreatedAt(Instant.now());
        device.setIsOnline(true);
        device.setConsecutiveMisses(0);
        return ResponseEntity.ok(deviceRepository.save(device));
    }

    @PostMapping("/meter/telemetry")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM','GATE_DEVICE')")
    public ResponseEntity<PrepaidMeterDeductionService.DeductionResult> processTelemetry(
            @RequestBody TelemetryRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        meterAccountRepository.findById(request.meterId())
                .ifPresent(acc -> IotAccessGuard.assertSameCommunity(principal, acc.getCommunityId(), "prepaid meter"));
        return ResponseEntity.ok(meterService.processTelemetryReading(
                request.meterId(), request.sequenceNumber(), request.deltaConsumption(), request.readingTimestamp()));
    }

    @PostMapping("/meter/{meterId}/recharge")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<PrepaidMeterAccount> rechargeMeter(
            @PathVariable Long meterId,
            @RequestBody Map<String, BigDecimal> body,
            @AuthenticationPrincipal UserPrincipal principal) {
        meterAccountRepository.findById(meterId)
                .ifPresent(acc -> IotAccessGuard.assertSameCommunity(principal, acc.getCommunityId(), "prepaid meter"));
        BigDecimal amount = body.get("amount");
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(meterService.rechargeAccount(meterId, amount));
    }

    @GetMapping("/meter/{communityId}/accounts")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<List<PrepaidMeterAccount>> getMeterAccounts(
            @PathVariable Long communityId,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, communityId, "meter accounts");
        return ResponseEntity.ok(meterService.getAccountsByCommunity(communityId));
    }

    @GetMapping("/meter/low-balance-alerts")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<List<PrepaidMeterDeductionService.LowBalanceAlert>> getLowBalanceAlerts() {
        return ResponseEntity.ok(meterService.checkLowBalanceAlerts());
    }

    @PostMapping("/meter/accounts")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<PrepaidMeterAccount> createMeterAccount(
            @RequestBody PrepaidMeterAccount account,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.resolveCommunityId(principal, account.getCommunityId());
        account.setCreatedAt(Instant.now());
        return ResponseEntity.ok(meterAccountRepository.save(account));
    }

    @GetMapping("/barrier/validate")
    @PreAuthorize("hasAuthority('Manage Gate') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM','GUARD','SECURITY')")
    public ResponseEntity<BarrierAccessService.BarrierDecision> validateBarrierAccess(
            @RequestParam @Positive Long communityId,
            @RequestParam @NotBlank @Size(max = 20) String credentialType,
            @RequestParam @NotBlank @Size(max = 100) String credentialValue,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, communityId, "barrier");
        return ResponseEntity.ok(barrierService.validateAccess(communityId, credentialType, credentialValue));
    }

    @PostMapping("/barrier/{communityId}/sync-cache")
    @PreAuthorize("hasAuthority('Manage Gate') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM','GUARD','SECURITY')")
    public ResponseEntity<Map<String, String>> syncBarrierCache(
            @PathVariable @Positive Long communityId,
            @Valid @RequestBody List<BarrierAccessService.@Valid CacheEntry> entries,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, communityId, "barrier cache");
        barrierService.syncCacheForCommunity(communityId, entries);
        return ResponseEntity.ok(Map.of("status", "synced", "count", String.valueOf(entries.size())));
    }

    @GetMapping("/barrier/{communityId}/cache-stats")
    @PreAuthorize("hasAuthority('View Admin') or hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','FM')")
    public ResponseEntity<BarrierAccessService.CacheStats> getBarrierCacheStats(
            @PathVariable Long communityId,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, communityId, "barrier cache");
        return ResponseEntity.ok(barrierService.getCacheStats(communityId));
    }

    public record HeartbeatRequest(String serialNumber, Integer latencyMs, Integer cpuPct,
                                   Integer memoryPct, Long uptimeSeconds, String firmwareVersion,
                                   Integer signalStrength) {}

    public record TelemetryRequest(Long meterId, long sequenceNumber, BigDecimal deltaConsumption,
                                   Instant readingTimestamp) {}
}
