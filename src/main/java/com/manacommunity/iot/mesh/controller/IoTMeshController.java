package com.manacommunity.iot.mesh.controller;

import com.manacommunity.iot.security.IotAccessGuard;
import com.manacommunity.iot.mesh.dto.IoTMeshDtos.*;
import com.manacommunity.iot.mesh.entity.IoTSensor;
import com.manacommunity.iot.mesh.entity.SensorAlertConfig;
import com.manacommunity.iot.mesh.entity.SensorAnomalyEvent;
import com.manacommunity.iot.mesh.service.IoTMeshService;
import com.manacommunity.common.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import com.manacommunity.common.user.security.UserPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/iot")
@RequiredArgsConstructor
public class IoTMeshController {

    private final IoTMeshService iotService;

    // ── Sensor registry ───────────────────────────────────────────────────

    @GetMapping("/sensors")
    public ResponseEntity<ApiResponse<List<IoTSensor>>> getSensors(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) Long communityId,
            @RequestParam(required = false) String type) {
        Long cid = IotAccessGuard.resolveCommunityId(principal, communityId);
        return ResponseEntity.ok(ApiResponse.ok(iotService.getSensors(cid, type)));
    }

    @PostMapping("/sensors")
    public ResponseEntity<ApiResponse<IoTSensor>> registerSensor(
            @RequestBody RegisterSensorRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        Long communityId = IotAccessGuard.resolveCommunityId(principal, req.communityId());
        return ResponseEntity.ok(ApiResponse.ok(iotService.registerSensor(communityId, req)));
    }

    @PutMapping("/sensors/{sensorId}")
    public ResponseEntity<ApiResponse<IoTSensor>> updateSensor(
            @PathVariable Long sensorId,
            @RequestBody RegisterSensorRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.assertSameCommunity(principal, iotService.getSensorCommunityId(sensorId), "sensor");
        return ResponseEntity.ok(ApiResponse.ok(iotService.updateSensor(sensorId, req)));
    }

    // ── Telemetry ─────────────────────────────────────────────────────────

    @PostMapping("/sensors/{sensorId}/reading")
    public ResponseEntity<ApiResponse<TelemetryPoint>> ingestReading(
            @PathVariable Long sensorId,
            @RequestBody IngestReadingRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.assertSameCommunity(principal, iotService.getSensorCommunityId(sensorId), "sensor");
        TelemetryPoint point = iotService.ingestReading(sensorId, req.value(), req.readingAt(), req.quality());
        return ResponseEntity.ok(ApiResponse.ok(point));
    }

    @PostMapping("/sensors/{sensorId}/poll")
    public ResponseEntity<ApiResponse<BigDecimal>> pollSensor(
            @PathVariable Long sensorId,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.assertSameCommunity(principal, iotService.getSensorCommunityId(sensorId), "sensor");
        return ResponseEntity.ok(ApiResponse.ok(iotService.pollSensor(sensorId)));
    }

    @GetMapping("/sensors/{sensorId}/trend")
    public ResponseEntity<ApiResponse<List<TelemetryPoint>>> getTrend(
            @PathVariable Long sensorId,
            @RequestParam(defaultValue = "24") int hours,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, iotService.getSensorCommunityId(sensorId), "sensor");
        return ResponseEntity.ok(ApiResponse.ok(iotService.getTelemetryTrend(sensorId, hours)));
    }

    @GetMapping("/sensors/{sensorId}/aggregates")
    public ResponseEntity<ApiResponse<List<DailyAggregate>>> getAggregates(
            @PathVariable Long sensorId,
            @RequestParam(defaultValue = "30") int days,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertSameCommunity(principal, iotService.getSensorCommunityId(sensorId), "sensor");
        return ResponseEntity.ok(ApiResponse.ok(iotService.getDailyAggregates(sensorId, days)));
    }

    // ── Alert configs ─────────────────────────────────────────────────────

    @PostMapping("/sensors/{sensorId}/alert-configs")
    public ResponseEntity<ApiResponse<SensorAlertConfig>> configureAlert(
            @PathVariable Long sensorId,
            @RequestBody AlertConfigRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.assertSameCommunity(principal, iotService.getSensorCommunityId(sensorId), "sensor");
        return ResponseEntity.ok(ApiResponse.ok(iotService.configureAlert(sensorId, req)));
    }

    // ── Anomaly management ────────────────────────────────────────────────

    @GetMapping("/anomalies")
    public ResponseEntity<ApiResponse<List<SensorAnomalyEvent>>> getActiveAnomalies(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) Long communityId) {
        Long cid = IotAccessGuard.resolveCommunityId(principal, communityId);
        return ResponseEntity.ok(ApiResponse.ok(iotService.getActiveAnomalies(cid)));
    }

    @RequestMapping(value = "/anomalies/{anomalyId}/resolve", method = {RequestMethod.PUT, RequestMethod.POST})
    public ResponseEntity<ApiResponse<SensorAnomalyEvent>> resolveAnomaly(
            @PathVariable Long anomalyId,
            @AuthenticationPrincipal UserPrincipal principal) {
        IotAccessGuard.assertManager(principal);
        IotAccessGuard.assertSameCommunity(principal, iotService.getAnomalyCommunityId(anomalyId), "anomaly");
        return ResponseEntity.ok(ApiResponse.ok(iotService.resolveAnomaly(anomalyId, principal.getId())));
    }

    // ── Emergency ─────────────────────────────────────────────────────────

    @PostMapping("/emergency")
    public ResponseEntity<ApiResponse<Void>> broadcastEmergency(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) Long communityId,
            @RequestBody EmergencyBroadcastRequest req) {
        IotAccessGuard.assertManager(principal);
        Long cid = IotAccessGuard.resolveCommunityId(principal, communityId);
        iotService.broadcastEmergency(cid, req.message(), req.severity());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
