package com.manacommunity.iot.communitymeter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CommunitySmartMeterServiceImpl implements CommunitySmartMeterService {

    private static final BigDecimal HIGH_CONSUMPTION_THRESHOLD = new BigDecimal("500");

    private final CommunitySmartMeterRepository meterRepository;
    private final MeterReadingRepository readingRepository;

    @Override
    public List<CommunitySmartMeter> getMeters(Long communityId, String flat, String type) {
        if (flat != null && !flat.isBlank()) {
            return meterRepository.findByCommunityIdAndFlatNumberOrderByMeterType(communityId, flat);
        }
        if (type != null && !type.isBlank()) {
            return meterRepository.findByCommunityIdAndMeterTypeOrderByFlatNumber(
                    communityId, CommunitySmartMeter.MeterType.valueOf(type.toUpperCase()));
        }
        return meterRepository.findByCommunityIdOrderByFlatNumber(communityId);
    }

    @Override
    public CommunitySmartMeter getMeter(Long communityId, Long id) {
        return meterRepository.findByIdAndCommunityId(id, communityId)
                .orElseThrow(() -> new IllegalArgumentException("Meter not found: " + id));
    }

    @Override
    @Transactional
    public CommunitySmartMeter createMeter(Long communityId, SmartMeterRequest request) {
        CommunitySmartMeter meter = CommunitySmartMeter.builder()
                .communityId(communityId)
                .flatNumber(request.flatNumber())
                .meterType(CommunitySmartMeter.MeterType.valueOf(request.meterType().toUpperCase()))
                .meterSerial(request.meterSerial())
                .location(request.location())
                .build();
        return meterRepository.save(meter);
    }

    @Override
    public List<MeterReading> getReadings(Long communityId, Long meterId, LocalDate from, LocalDate to) {
        meterRepository.findByIdAndCommunityId(meterId, communityId)
                .orElseThrow(() -> new IllegalArgumentException("Meter not found: " + meterId));

        if (from != null && to != null) {
            return readingRepository.findByMeterIdAndReadingDateBetweenOrderByReadingDateDesc(meterId, from, to);
        }
        return readingRepository.findByMeterIdOrderByReadingDateDesc(meterId);
    }

    @Override
    @Transactional
    public MeterReading addReading(Long communityId, Long meterId, MeterReadingRequest request) {
        CommunitySmartMeter meter = meterRepository.findByIdAndCommunityId(meterId, communityId)
                .orElseThrow(() -> new IllegalArgumentException("Meter not found: " + meterId));

        MeterReading reading = MeterReading.builder()
                .meter(meter)
                .readingValue(request.readingValue())
                .readingDate(request.readingDate())
                .consumption(request.consumption())
                .unit(request.unit())
                .billedAmount(request.billedAmount())
                .build();

        MeterReading saved = readingRepository.save(reading);

        meter.setLastReading(request.readingValue());
        meter.setLastReadingDate(request.readingDate());
        meterRepository.save(meter);

        return saved;
    }

    @Override
    public List<MeterReading> getAlerts(Long communityId) {
        return readingRepository.findHighConsumptionAlerts(communityId, HIGH_CONSUMPTION_THRESHOLD);
    }

    @Override
    public Map<String, Object> getCommunityUsage(Long communityId, String type, Integer month, Integer year) {
        LocalDate now = LocalDate.now();
        int m = month != null ? month : now.getMonthValue();
        int y = year != null ? year : now.getYear();

        CommunitySmartMeter.MeterType meterType = type != null
                ? CommunitySmartMeter.MeterType.valueOf(type.toUpperCase())
                : CommunitySmartMeter.MeterType.ELECTRICITY;

        BigDecimal totalConsumption = readingRepository.sumConsumptionByCommunityAndTypeAndMonth(
                communityId, meterType, m, y);

        Map<String, Object> usage = new HashMap<>();
        usage.put("type", meterType);
        usage.put("month", m);
        usage.put("year", y);
        usage.put("totalConsumption", totalConsumption);
        return usage;
    }
}
