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
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CashLedgerEntryResponse {
    UUID entryId;
    LocalDate entryDate;
    OffsetDateTime postedAt;
    String direction;
    String sourceType;
    String documentCode;
    String category;
    String counterpartyName;
    String description;
    String debitAccount;
    String creditAccount;
    BigDecimal inflowAmount;
    BigDecimal outflowAmount;
    BigDecimal runningBalance;
    String bankReferenceNo;
}
