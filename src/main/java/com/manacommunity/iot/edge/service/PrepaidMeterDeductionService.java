package com.manacommunity.iot.edge.service;

import com.manacommunity.iot.edge.entity.PrepaidMeterAccount;
import com.manacommunity.iot.edge.repository.PrepaidMeterAccountRepository;
import com.manacommunity.iot.platform.websocket.IoTAlertsRedisPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class PrepaidMeterDeductionService {

    private final PrepaidMeterAccountRepository accountRepository;
    private final ObjectProvider<IoTAlertsRedisPublisher> iotAlertsPublisherProvider;

    @Transactional
    public PrepaidMeterAccount switchTariffSource(Long meterId, String tariffSource) {
        if (!"GRID".equalsIgnoreCase(tariffSource) && !"DG_BACKUP".equalsIgnoreCase(tariffSource)) {
            throw new IllegalArgumentException("Unsupported tariff source: " + tariffSource);
        }
        PrepaidMeterAccount account = accountRepository.findByMeterIdForUpdate(meterId)
                .orElseThrow(() -> new IllegalArgumentException("No prepaid account for meter: " + meterId));
        account.setActiveTariffSource(tariffSource.toUpperCase(Locale.ROOT));
        return accountRepository.save(account);
    }

    @Transactional
    public DeductionResult processTelemetryReading(Long meterId, long sequenceNumber,
                                                   BigDecimal deltaConsumption, Instant readingTimestamp) {
        return processTelemetryReading(meterId, sequenceNumber, deltaConsumption, readingTimestamp, null);
    }

    @Transactional
    public DeductionResult processTelemetryReading(Long meterId, long sequenceNumber,
                                                   BigDecimal deltaConsumption, Instant readingTimestamp,
                                                   String overrideTariffSource) {
        PrepaidMeterAccount account = accountRepository.findByMeterIdForUpdate(meterId)
                .orElseThrow(() -> new IllegalArgumentException("No prepaid account for meter: " + meterId));

        if (!Boolean.TRUE.equals(account.getActive())) {
            return new DeductionResult(meterId, false, "Account inactive", BigDecimal.ZERO, account.getBalance());
        }
        if (sequenceNumber <= account.getLastSequenceNumber()) {
            return new DeductionResult(meterId, false, "Duplicate/out-of-order packet (seq " + sequenceNumber + ")",
                    BigDecimal.ZERO, account.getBalance());
        }
        if (deltaConsumption.compareTo(BigDecimal.ZERO) <= 0) {
            account.setLastSequenceNumber(sequenceNumber);
            accountRepository.save(account);
            return new DeductionResult(meterId, true, "Zero consumption", BigDecimal.ZERO, account.getBalance());
        }

        String effectiveSource = overrideTariffSource != null && !overrideTariffSource.isBlank()
                ? overrideTariffSource.toUpperCase(Locale.ROOT)
                : (account.getActiveTariffSource() != null ? account.getActiveTariffSource() : "GRID");
        BigDecimal applicableRate = "DG_BACKUP".equals(effectiveSource) && account.getDgRatePerUnit() != null
                ? account.getDgRatePerUnit()
                : account.getRatePerUnit();

        BigDecimal cost = deltaConsumption.multiply(applicableRate).setScale(4, RoundingMode.HALF_UP);
        BigDecimal newBalance = account.getBalance().subtract(cost);

        account.setBalance(newBalance);
        account.setLastSequenceNumber(sequenceNumber);
        account.setTotalConsumed(account.getTotalConsumed().add(deltaConsumption));
        account.setLastDeductionAt(Instant.now());

        boolean lowBalanceTriggered = false;
        if (newBalance.compareTo(account.getLowBalanceThreshold()) <= 0 && !Boolean.TRUE.equals(account.getLowBalanceAlertSent())) {
            account.setLowBalanceAlertSent(true);
            lowBalanceTriggered = true;
        }

        boolean disconnectTriggered = false;
        if (newBalance.compareTo(BigDecimal.ZERO) <= 0 && !Boolean.TRUE.equals(account.getIsDisconnected())) {
            account.setIsDisconnected(true);
            disconnectTriggered = true;
        }

        accountRepository.save(account);

        if (disconnectTriggered) {
            dispatchMeterRelayCommand(account, "DISCONNECT_RELAY", "Prepaid balance exhausted");
        } else if (lowBalanceTriggered) {
            dispatchMeterRelayCommand(account, "LOW_BALANCE_WARNING", "Balance below threshold");
        }

        String message = "Deducted " + cost + " for " + deltaConsumption + " units";
        if (lowBalanceTriggered) message += " [LOW BALANCE ALERT]";
        if (disconnectTriggered) message += " [DISCONNECTED]";
        return new DeductionResult(meterId, true, message, cost, newBalance, lowBalanceTriggered, disconnectTriggered);
    }

    @Transactional
    public PrepaidMeterAccount rechargeAccount(Long meterId, BigDecimal amount) {
        PrepaidMeterAccount account = accountRepository.findByMeterId(meterId)
                .orElseThrow(() -> new IllegalArgumentException("No prepaid account for meter: " + meterId));

        boolean wasDisconnected = Boolean.TRUE.equals(account.getIsDisconnected());
        account.setBalance(account.getBalance().add(amount));
        if (account.getBalance().compareTo(account.getLowBalanceThreshold()) > 0) {
            account.setLowBalanceAlertSent(false);
        }
        if (account.getBalance().compareTo(BigDecimal.ZERO) > 0) {
            account.setIsDisconnected(false);
        }
        PrepaidMeterAccount saved = accountRepository.save(account);
        if (wasDisconnected && !Boolean.TRUE.equals(saved.getIsDisconnected())) {
            dispatchMeterRelayCommand(saved, "RECONNECT_RELAY", "Balance restored via recharge");
        }
        return saved;
    }

    private void dispatchMeterRelayCommand(PrepaidMeterAccount account, String action, String reason) {
        IoTAlertsRedisPublisher pub = iotAlertsPublisherProvider.getIfAvailable();
        if (pub == null || account.getCommunityId() == null) return;
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("eventType", "PREPAID_METER_RELAY");
            payload.put("action", action);
            payload.put("meterId", account.getMeterId());
            payload.put("unitNumber", account.getUnitNumber() != null ? account.getUnitNumber() : "");
            payload.put("balance", account.getBalance());
            payload.put("threshold", account.getLowBalanceThreshold());
            payload.put("disconnected", Boolean.TRUE.equals(account.getIsDisconnected()));
            payload.put("reason", reason);
            payload.put("timestamp", Instant.now().toString());
            pub.publishAlert(account.getCommunityId(), payload);
        } catch (Exception ex) {
            log.warn("Failed to publish meter relay command {} for meter {}: {}", action, account.getMeterId(), ex.getMessage());
        }
    }

    public List<PrepaidMeterAccount> getAccountsByCommunity(Long communityId) {
        return accountRepository.findByCommunityId(communityId);
    }

    public List<LowBalanceAlert> checkLowBalanceAlerts() {
        return accountRepository.findAccountsNeedingLowBalanceAlert().stream()
                .map(a -> new LowBalanceAlert(a.getMeterId(), a.getCommunityId(),
                        a.getUnitNumber(), a.getBalance(), a.getLowBalanceThreshold()))
                .toList();
    }

    public record DeductionResult(Long meterId, boolean success, String message,
                                  BigDecimal amountDeducted, BigDecimal remainingBalance,
                                  boolean lowBalanceAlert, boolean disconnected) {
        public DeductionResult(Long meterId, boolean success, String message,
                               BigDecimal amountDeducted, BigDecimal remainingBalance) {
            this(meterId, success, message, amountDeducted, remainingBalance, false, false);
        }
    }

    public record LowBalanceAlert(Long meterId, Long communityId, String unitNumber,
                                  BigDecimal balance, BigDecimal threshold) {}
}
