package com.manacommunity.iot.utilitymeter.repository;

import com.manacommunity.iot.utilitymeter.entity.SmartMeterTest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SmartMeterTestRepository extends JpaRepository<SmartMeterTest, Long> {
}
