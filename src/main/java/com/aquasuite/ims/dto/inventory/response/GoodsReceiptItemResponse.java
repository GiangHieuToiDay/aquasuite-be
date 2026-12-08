package com.aquasuite.ims.dto.inventory.response;

import lombok.Builder;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Một dòng chi tiết của phiếu nhập kho trả về cho client (UC-32).
 *
 * @param goodsReceiptItemId  khóa dòng phiếu nhập
 * @param purchaseOrderItemId dòng đơn mua hàng tương ứng
 * @param variantId           SKU/variant đã nhập
 * @param sku                 mã SKU hiển thị (được bổ sung từ dòng PO)
 * @param productName         tên sản phẩm hiển thị (được bổ sung từ dòng PO)
 * @param unit                đơn vị tính
 * @param orderedQty          số lượng đặt trên đơn mua hàng (PO) để đối chiếu
 * @param quantity            số lượng thực nhận trên dòng này
 * @param unitCost            đơn giá nhập áp dụng
 * @param lineTotal           thành tiền dòng = quantity × unitCost
 */
@Builder
public record GoodsReceiptItemResponse(
        UUID goodsReceiptItemId,
        UUID purchaseOrderItemId,
        UUID variantId,
        String sku,
        String productName,
        String unit,
        BigDecimal orderedQty,
        BigDecimal quantity,
        BigDecimal unitCost,
        BigDecimal lineTotal
) {}
