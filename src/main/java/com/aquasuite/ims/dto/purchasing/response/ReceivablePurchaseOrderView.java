package com.aquasuite.ims.dto.purchasing.response;

import com.aquasuite.ims.enums.purchasing.ContractPaymentType;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Snapshot công khai của một đơn mua hàng phục vụ nghiệp vụ nhập kho (UC-32).
 */
public record ReceivablePurchaseOrderView(
        UUID purchaseOrderId,
        String poCode,
        String status,
        boolean receivable,
        String warehouseCode,
        UUID supplierId,
        List<ReceivableItemView> items,
        ContractPaymentType paymentType,
        Integer paymentDays,
        LocalDate paymentDueDate
) {
    public ReceivablePurchaseOrderView(
            UUID purchaseOrderId,
            String poCode,
            String status,
            boolean receivable,
            String warehouseCode,
            UUID supplierId,
            List<ReceivableItemView> items) {
        this(purchaseOrderId, poCode, status, receivable, warehouseCode, supplierId, items, null, null, null);
    }
}
