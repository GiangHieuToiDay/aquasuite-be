package com.aquasuite.ims.service.purchasing.helper;

import java.util.UUID;

/**
 * Kiểm tra xem báo giá NCC đã bị khóa bởi đơn mua hàng ở trạng thái CONFIRMED trở đi hay chưa.
 * Mặc định trả về false ở PR 4; sẽ được PR 5 nối với purchase_orders.supplier_quotation_id.
 */
public interface SupplierQuotationPoLockChecker {
    boolean hasConfirmedOrLaterPo(UUID supplierQuotationId);
}
