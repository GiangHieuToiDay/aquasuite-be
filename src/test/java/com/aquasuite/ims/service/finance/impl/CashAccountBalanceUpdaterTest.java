package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.aquasuite.ims.repository.finance.CashAccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CashAccountBalanceUpdaterTest {

    @Mock private CashAccountRepository cashAccounts;
    @InjectMocks private CashAccountBalanceUpdater updater;

    @Test
    void creditVerifiedReceiptAddsAmountToDefaultActiveCashOrBankAccount() {
        UUID cashId = UUID.randomUUID();
        CashAccount cashAccount = CashAccount.builder()
                .cashAccountId(cashId)
                .accountCode("CASH_MAIN")
                .accountType(CashAccountType.CASH)
                .currentBalance(new BigDecimal("1000000.00"))
                .status(CashAccountStatus.ACTIVE)
                .isDefault(true)
                .build();
        when(cashAccounts.findFirstByAccountTypeAndIsDefaultTrueAndStatus(
                CashAccountType.CASH, CashAccountStatus.ACTIVE)).thenReturn(Optional.of(cashAccount));
        when(cashAccounts.findByIdForUpdate(cashId)).thenReturn(Optional.of(cashAccount));

        updater.creditVerifiedReceipt("CASH", new BigDecimal("500000.00"));

        assertThat(cashAccount.getCurrentBalance()).isEqualByComparingTo("1500000.00");
        verify(cashAccounts).save(cashAccount);

        UUID bankId = UUID.randomUUID();
        CashAccount bankAccount = CashAccount.builder()
                .cashAccountId(bankId)
                .accountCode("BANK_MAIN")
                .accountType(CashAccountType.BANK)
                .currentBalance(new BigDecimal("2000000.00"))
                .status(CashAccountStatus.ACTIVE)
                .isDefault(true)
                .build();
        when(cashAccounts.findFirstByAccountTypeAndIsDefaultTrueAndStatus(
                CashAccountType.BANK, CashAccountStatus.ACTIVE)).thenReturn(Optional.of(bankAccount));
        when(cashAccounts.findByIdForUpdate(bankId)).thenReturn(Optional.of(bankAccount));

        updater.creditVerifiedReceipt("BANK_TRANSFER", new BigDecimal("750000.00"));

        assertThat(bankAccount.getCurrentBalance()).isEqualByComparingTo("2750000.00");
        verify(cashAccounts).save(bankAccount);
    }
}
