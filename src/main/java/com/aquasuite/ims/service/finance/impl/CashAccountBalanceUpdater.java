package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.aquasuite.ims.repository.finance.CashAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Keeps default ACTIVE {@link CashAccount#getCurrentBalance()} synchronized whenever customer
 * receipts become {@code VERIFIED}, matching cash ledger inflows in {@link PaymentVoucherServiceImpl}.
 */
@Service
@RequiredArgsConstructor
public class CashAccountBalanceUpdater {

    private final CashAccountRepository cashAccounts;

    @Transactional(propagation = Propagation.MANDATORY)
    public void creditVerifiedReceipt(String paymentMethod, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            return;
        }
        CashAccountType type = "CASH".equalsIgnoreCase(paymentMethod)
                ? CashAccountType.CASH
                : CashAccountType.BANK;
        Optional<CashAccount> targetOpt = cashAccounts
                .findFirstByAccountTypeAndIsDefaultTrueAndStatus(type, CashAccountStatus.ACTIVE)
                .or(() -> cashAccounts
                        .findByStatusOrderByAccountTypeAscIsDefaultDescAccountCodeAsc(CashAccountStatus.ACTIVE)
                        .stream()
                        .filter(acc -> acc.getAccountType() == type)
                        .findFirst());
        if (targetOpt.isEmpty()) {
            return;
        }
        UUID accountId = targetOpt.get().getCashAccountId();
        CashAccount locked = cashAccounts.findByIdForUpdate(accountId).orElse(targetOpt.get());
        BigDecimal current = locked.getCurrentBalance() != null ? locked.getCurrentBalance() : BigDecimal.ZERO;
        locked.setCurrentBalance(current.add(amount));
        cashAccounts.save(locked);
    }
}
