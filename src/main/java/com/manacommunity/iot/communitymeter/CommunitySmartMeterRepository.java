package com.manacommunity.iot.communitymeter;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository("communitySmartMeterRepository")
public interface CommunitySmartMeterRepository extends JpaRepository<CommunitySmartMeter, Long> {

    List<CommunitySmartMeter> findByCommunityIdOrderByFlatNumber(Long communityId);

    List<CommunitySmartMeter> findByCommunityIdAndFlatNumberOrderByMeterType(Long communityId, String flatNumber);

    List<CommunitySmartMeter> findByCommunityIdAndMeterTypeOrderByFlatNumber(Long communityId, CommunitySmartMeter.MeterType meterType);

    Optional<CommunitySmartMeter> findByIdAndCommunityId(Long id, Long communityId);
}
