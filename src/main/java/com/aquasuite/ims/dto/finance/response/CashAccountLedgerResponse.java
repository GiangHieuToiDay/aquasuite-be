package com.aquasuite.ims.dto.finance.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CashAccountLedgerResponse {
    CashAccountResponse account;
    String ledgerBookCode;
    LocalDate fromDate;
    LocalDate toDate;
    BigDecimal openingBalance;
    BigDecimal totalInflow;
    BigDecimal totalOutflow;
    BigDecimal closingBalance;
    List<CashLedgerEntryResponse> entries;
}
