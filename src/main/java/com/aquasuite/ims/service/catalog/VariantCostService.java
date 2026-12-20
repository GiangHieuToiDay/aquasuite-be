package com.aquasuite.ims.service.catalog;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.UUID;

/**
 * Contract công khai của Catalog để phân hệ kho cập nhật giá vốn SKU khi nhập hàng.
 * Các phương thức chạy trong transaction của phiếu nhập (MANDATORY).
 */
public interface VariantCostService {

    /**
     * Khóa các SKU sắp nhập theo thứ tự cố định. Phải gọi trước khi khóa dòng tồn, cùng thứ tự
     * SKU → tồn với luồng xóa SKU để tránh deadlock.
     */
    void lockForReceipt(Collection<UUID> variantIds);

    /**
     * Tính lại giá vốn bình quân gia quyền sau một lần nhập:
     * (tồn trước × giá vốn cũ + số nhập × đơn giá nhập) ÷ (tồn trước + số nhập).
     *
     * <p>Đơn giá nhập không dương (hàng tặng, chưa có giá): giữ nguyên giá vốn. Chưa còn tồn hoặc
     * chưa có giá vốn cũ: lấy thẳng đơn giá nhập.</p>
     *
     * @param onHandBefore tổng tồn thực tế của SKU trước khi cộng số nhập
     * @param receiptCode  mã phiếu nhập, ghi vào nhật ký thay đổi giá
     */
    void applyReceiptCost(UUID variantId, BigDecimal onHandBefore, BigDecimal receivedQty,
                          BigDecimal unitCost, String receiptCode, UUID actorId);
}
