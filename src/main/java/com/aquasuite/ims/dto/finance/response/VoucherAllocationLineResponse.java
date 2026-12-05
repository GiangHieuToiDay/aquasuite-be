package com.aquasuite.ims.dto.finance.response;

import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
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
public class VoucherAllocationLineResponse {
    UUID allocationId;
    UUID supplierInvoiceId;
    String systemInvoiceCode;
    String supplierInvoiceNo;
    LocalDate invoiceDate;
    LocalDate dueDate;
    BigDecimal invoiceTotalAmount;
    BigDecimal allocatedAmount;
    BigDecimal discountAmount;
    SupplierAllocationStatus status;
    OffsetDateTime createdAt;
    OffsetDateTime reversedAt;
}
