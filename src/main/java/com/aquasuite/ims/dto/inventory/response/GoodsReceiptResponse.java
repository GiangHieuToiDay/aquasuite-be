package com.aquasuite.ims.dto.inventory.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Thông tin một phiếu nhập kho trả về cho client (UC-32).
 *
 * <p>Theo Hướng B, phiếu được trả về luôn ở trạng thái CONFIRMED (đã cộng tồn và bất biến).
 * Trường {@code items} và các trường tham chiếu hiển thị (PO, nhà cung cấp, người lập/xác nhận,
 * tổng số lượng) được điền đầy đủ ở API chi tiết và tạo phiếu; API danh sách để null nhằm nhẹ payload.</p>
 */
@Builder
public record GoodsReceiptResponse(
        UUID goodsReceiptId,
        String receiptCode,
        UUID purchaseOrderId,
        String poCode,
        String warehouseCode,
        UUID supplierId,
        String supplierCode,
        String supplierName,
        String supplierPhone,
        String supplierAddress,
        String supplierTaxCode,
        String status,
        LocalDate receiptDate,
        String supplierInvoiceNo,
        String invoiceImageUrl,
        BigDecimal totalAmount,
        BigDecimal totalQuantity,
        Integer itemCount,
        String note,
        UUID createdBy,
        String createdByName,
        UUID confirmedBy,
        String confirmedByName,
        OffsetDateTime confirmedAt,
        OffsetDateTime createdAt,
        List<GoodsReceiptItemResponse> items
) {}
