package com.aquasuite.ims.dto.finance.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PaymentVoucherStatsResponse {
    long draftCount;
    long pendingApprovalCount;
    BigDecimal pendingApprovalAmount;
    long approvedAwaitPaymentCount;
    BigDecimal approvedAwaitPaymentAmount;
    long paidInPeriodCount;
    BigDecimal paidInPeriodAmount;
    BigDecimal paidPnlExpenseAmount;
    long pendingRefundCandidatesCount;
    BigDecimal pendingRefundCandidatesAmount;
    long lowBalanceAccountsCount;
}
