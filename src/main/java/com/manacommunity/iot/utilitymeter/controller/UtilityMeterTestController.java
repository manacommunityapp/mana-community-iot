package com.manacommunity.iot.utilitymeter.controller;

import com.manacommunity.iot.utilitymeter.entity.SmartMeterTest;
import com.manacommunity.iot.utilitymeter.entity.TankerPatrolTest;
import com.manacommunity.iot.utilitymeter.repository.SmartMeterTestRepository;
import com.manacommunity.iot.utilitymeter.repository.TankerPatrolTestRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Profile("!prod")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@RestController
@RequestMapping("/api/utility-meter-test")
public class UtilityMeterTestController {

    private final SmartMeterTestRepository meterRepo;
    private final TankerPatrolTestRepository patrolRepo;

    public UtilityMeterTestController(SmartMeterTestRepository meterRepo, TankerPatrolTestRepository patrolRepo) {
        this.meterRepo = meterRepo;
        this.patrolRepo = patrolRepo;
    }

    public record UtilityDashboard(int totalTests, int passed, int failed, int pending, double passRate,
                                   List<SmartMeterTest> meterTests, List<TankerPatrolTest> patrolTests) {}

    @GetMapping("/dashboard")
    public ResponseEntity<UtilityDashboard> getDashboard() {
        var m = meterRepo.findAll();
        var p = patrolRepo.findAll();
        int total = m.size() + p.size();
        if (total == 0) return seedDemo();
        long pass = m.stream().filter(t -> t.getTestResult() == SmartMeterTest.TestResult.PASS).count()
                + p.stream().filter(t -> t.getTestResult() == TankerPatrolTest.TestResult.PASS).count();
        long fail = total - pass;
        return ResponseEntity.ok(new UtilityDashboard(total, (int) pass, (int) fail, 0, Math.round(pass * 1000.0 / total) / 10.0, m, p));
    }

    @PostMapping("/seed-demo")
    public ResponseEntity<UtilityDashboard> seedDemo() {
        var m1 = SmartMeterTest.builder().communityId("COMM-001").testCaseCode("MTR-001").testCaseName("Out-of-order 15-min readings reordered")
                .scenario(SmartMeterTest.MeterScenario.OUT_OF_ORDER_READINGS).meterType(SmartMeterTest.MeterType.ELECTRICITY)
                .flatNumber("A-301").currentBalance(1250.0).autoCutoffThreshold(0).autoCutoffTriggered(false)
                .readingIntervalMinutes(15).outOfOrderReadings(3).readingsReordered(true)
                .tariffSource(SmartMeterTest.TariffSource.GRID).tariffRatePerUnit(8.5).dgTariffRatePerUnit(14.0).tariffSwitchCorrect(true)
                .testResult(SmartMeterTest.TestResult.PASS).failureReason("").build();

        var m2 = SmartMeterTest.builder().communityId("COMM-001").testCaseCode("MTR-002").testCaseName("Negative balance — auto-cutoff not triggered")
                .scenario(SmartMeterTest.MeterScenario.NEGATIVE_BALANCE_AUTO_CUTOFF).meterType(SmartMeterTest.MeterType.ELECTRICITY)
                .flatNumber("B-105").currentBalance(-45.0).autoCutoffThreshold(0).autoCutoffTriggered(false)
                .readingIntervalMinutes(15).outOfOrderReadings(0).readingsReordered(false)
                .tariffSource(SmartMeterTest.TariffSource.GRID).tariffRatePerUnit(8.5).dgTariffRatePerUnit(14.0).tariffSwitchCorrect(true)
                .testResult(SmartMeterTest.TestResult.FAIL).failureReason("Balance ₹-45 but meter not cut off — relay command not sent to smart meter").build();

        var p1 = TankerPatrolTest.builder().communityId("COMM-001").testCaseCode("PTL-001").testCaseName("Guard QR scan — valid GPS location")
                .scenario(TankerPatrolTest.PatrolScenario.QR_SCAN_VALID_LOCATION).verificationType(TankerPatrolTest.VerificationType.QR_CODE)
                .guardName("Ramesh").checkpointName("Gate 2 Booth").scannedLatitude(12.9716).scannedLongitude(77.5946)
                .expectedLatitude(12.9716).expectedLongitude(77.5946).gpsDeviationMeters(2.3).gpsSpoofDetected(false)
                .tankerVendor("").entryWeightKg(0).exitWeightKg(0).deliveredLiters(0).invoicedLiters(0).volumeVariancePercent(0)
                .testResult(TankerPatrolTest.TestResult.PASS).failureReason("").build();

        meterRepo.saveAll(List.of(m1, m2));
        patrolRepo.saveAll(List.of(p1));
        return ResponseEntity.ok(new UtilityDashboard(3, 2, 1, 0, 66.7, List.of(m1, m2), List.of(p1)));
    }
}
