package com.manacommunity.iot.devices.repository;

import com.manacommunity.iot.devices.entity.SmartDevice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SmartDeviceRepository extends JpaRepository<SmartDevice, Long> {
    List<SmartDevice> findByCommunityId(Long communityId);
    List<SmartDevice> findByCommunityIdAndDeviceType(Long communityId, String deviceType);
}
