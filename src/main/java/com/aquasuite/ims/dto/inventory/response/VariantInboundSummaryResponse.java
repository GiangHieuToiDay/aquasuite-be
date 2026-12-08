package com.aquasuite.ims.dto.inventory.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Thông tin tóm tắt lượng hàng đang chờ về từ PO và trạng thái RFQ mở theo từng SKU trên màn Quản lý Tồn kho.
 *
 * @param restockActionHint NEED_ORDER | INCOMING_PARTIAL | INCOMING_COVERED | NONE
 * @param rfqState          NONE | WAITING_QUOTE | QUOTED
 */
@Builder
public record VariantInboundSummaryResponse(
        UUID variantId,
        BigDecimal incomingQty,
        int openPoCount,
        LocalDate nearestExpectedDate,
        boolean hasOverduePo,
        BigDecimal suggestedOrderQty,
        String restockActionHint,
        int openRfqCount,
        BigDecimal pendingRfqQty,
        String rfqState
) {}
