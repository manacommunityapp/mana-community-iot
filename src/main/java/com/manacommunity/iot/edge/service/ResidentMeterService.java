package com.manacommunity.iot.edge.service;

import com.manacommunity.common.exception.InvalidInputException;
import com.manacommunity.common.exception.UnauthorizedActionException;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.iot.edge.entity.PrepaidMeterAccount;
import com.manacommunity.iot.edge.repository.PrepaidMeterAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ResidentMeterService {

    static final BigDecimal LARGEST_TOP_UP = new BigDecimal("50000");

    private final PrepaidMeterAccountRepository meters;
    private final PrepaidMeterDeductionService deductions;
    private final ObjectProvider<JdbcTemplate> jdbcProvider;

    public record MeterView(Long meterId, String unitNumber, BigDecimal balance, BigDecimal lowBalanceThreshold,
                            BigDecimal ratePerUnit, BigDecimal totalConsumed, boolean lowBalance, boolean disconnected,
                            BigDecimal walletBalance) {}

    @Transactional(readOnly = true)
    public List<MeterView> mine(AppUser resident) {
        Long communityId = communityOf(resident);
        String flat = flatOf(resident);
        BigDecimal advance = getWalletBalance(resident.getId(), communityId);
        return meters.findByCommunityId(communityId).stream()
                .filter(m -> Boolean.TRUE.equals(m.getActive()) && sameFlat(m, flat))
                .map(m -> view(m, advance))
                .toList();
    }

    @Transactional
    public MeterView rechargeFromWallet(AppUser resident, Long meterId, BigDecimal amount) {
        Long communityId = communityOf(resident);
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidInputException("Enter an amount above zero.");
        }
        if (amount.compareTo(LARGEST_TOP_UP) > 0) {
            throw new InvalidInputException("One top-up can be at most ₹" + LARGEST_TOP_UP.toPlainString() + ".");
        }
        PrepaidMeterAccount account = meters.findByMeterIdForUpdate(meterId)
                .filter(m -> communityId.equals(m.getCommunityId()) && sameFlat(m, flatOf(resident)))
                .orElseThrow(() -> new UnauthorizedActionException("That meter is not on your flat"));

        debitWallet(resident.getId(), communityId, meterId, amount);
        PrepaidMeterAccount recharged = deductions.rechargeAccount(account.getMeterId(), amount);
        return view(recharged, getWalletBalance(resident.getId(), communityId));
    }

    private BigDecimal getWalletBalance(Long userId, Long communityId) {
        JdbcTemplate jdbc = jdbcProvider.getIfAvailable();
        if (jdbc == null) return BigDecimal.ZERO;
        try {
            BigDecimal bal = jdbc.queryForObject(
                    "SELECT COALESCE(balance, 0) FROM wallet_account WHERE user_id = ? AND community_id = ?",
                    BigDecimal.class, userId, communityId);
            return bal != null ? bal : BigDecimal.ZERO;
        } catch (DataAccessException e) {
            return BigDecimal.ZERO;
        }
    }

    private void debitWallet(Long userId, Long communityId, Long meterId, BigDecimal amount) {
        JdbcTemplate jdbc = jdbcProvider.getIfAvailable();
        if (jdbc == null) {
            throw new IllegalStateException("Wallet service connection unavailable.");
        }
        try {
            int updated = jdbc.update(
                    "UPDATE wallet_account SET balance = balance - ?, updated_at = CURRENT_TIMESTAMP " +
                    "WHERE user_id = ? AND community_id = ? AND balance >= ?",
                    amount, userId, communityId, amount);
            if (updated == 0) {
                throw new InvalidInputException("Insufficient advance wallet balance for meter recharge.");
            }
            try {
                jdbc.update(
                        "INSERT INTO wallet_ledger_entry (user_id, community_id, entry_type, amount, reference_type, reference_id, description, created_at) " +
                        "VALUES (?, ?, 'DEBIT', ?, 'METER_RECHARGE', ?, 'Prepaid meter recharge', CURRENT_TIMESTAMP)",
                        userId, communityId, amount, String.valueOf(meterId));
            } catch (DataAccessException ignored) {}
        } catch (InvalidInputException e) {
            throw e;
        } catch (DataAccessException e) {
            throw new IllegalStateException("Failed to debit wallet for meter recharge.", e);
        }
    }

    private static MeterView view(PrepaidMeterAccount m, BigDecimal advance) {
        boolean low = m.getBalance().compareTo(m.getLowBalanceThreshold()) <= 0;
        return new MeterView(m.getMeterId(), m.getUnitNumber(), m.getBalance(), m.getLowBalanceThreshold(), m.getRatePerUnit(),
                m.getTotalConsumed(), low, Boolean.TRUE.equals(m.getIsDisconnected()), advance);
    }

    static boolean sameFlat(PrepaidMeterAccount meter, String flat) {
        return meter.getUnitNumber() != null && !flat.isEmpty() && meter.getUnitNumber().trim().equalsIgnoreCase(flat);
    }

    private static String flatOf(AppUser resident) {
        return resident.getFlatNo() == null ? "" : resident.getFlatNo().trim();
    }

    private static Long communityOf(AppUser resident) {
        if (resident.getCommunity() == null) {
            throw new UnauthorizedActionException("You are not linked to a community");
        }
        return resident.getCommunity().getId();
    }
}
