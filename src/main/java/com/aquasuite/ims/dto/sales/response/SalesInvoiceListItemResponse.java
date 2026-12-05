package com.aquasuite.ims.dto.sales.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** DTO tóm tắt một hóa đơn bán hàng phục vụ màn hình Quản lý Hóa đơn & HĐ điện tử cho Kế toán. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalesInvoiceListItemResponse {

    private UUID invoiceId;
    private String invoiceCode;
    private UUID orderId;
    private String orderCode;
    private String orderStatus;
    private String paymentStatus;
    private UUID customerId;
    private String customerCode;
    private String customerName;
    private String customerPhone;
    private String invoiceType;
    private String status;
    private Integer batchNo;
    private String batchName;
    private OffsetDateTime issueDate;
    private OffsetDateTime issuedAt;
    private LocalDate dueDate;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;
    private String invoiceSymbol;
    private String providerCode;
    private String providerInvoiceId;
    private OffsetDateTime signedAt;
    private boolean electronicallyIntegrated;
    private boolean eligibleForElectronicLink;
    private OffsetDateTime createdAt;
}
