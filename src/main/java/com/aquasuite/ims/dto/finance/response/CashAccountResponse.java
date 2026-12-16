package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CashAccountResponse {
    UUID cashAccountId;
    String accountCode;
    String accountName;
    CashAccountType accountType;
    String bankName;
    String bankBranch;
    String bankAccountNo;
    String accountHolder;
    BigDecimal openingBalance;
    BigDecimal currentBalance;
    BigDecimal minAlertBalance;
    boolean lowBalanceAlert;
    Boolean isDefault;
    CashAccountStatus status;
    String note;
    OffsetDateTime createdAt;
    OffsetDateTime updatedAt;
}
