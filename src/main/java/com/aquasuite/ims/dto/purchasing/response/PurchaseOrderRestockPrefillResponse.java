package com.aquasuite.ims.dto.purchasing.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Dữ liệu khởi tạo (auto-fill) cho màn hình Tạo Đơn mua hàng (PO Draft) khi điều hướng từ
 * màn hình Tra cứu tồn kho (UC-16.1) sang theo một hoặc nhiều SKU ({@code variantId}).
 * Hệ thống chỉ gợi ý sẵn thông tin (NCC, số lượng dự kiến, hàng đang về) để nhân viên
 * kiểm tra, điều chỉnh và tự quyết định tạo PO (tuân thủ GBR-TH-02 / GBR-TH-03).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PurchaseOrderRestockPrefillResponse {

    /**
     * Nhà cung cấp ACTIVE ưu tiên chọn sẵn trên form PO (null nếu chưa có NCC gắn với sản phẩm
     * hoặc nhiều SKU không có NCC chung).
     */
    private UUID preferredSupplierId;

    /**
     * Các nhà cung cấp ACTIVE có cung ứng ít nhất một trong các SKU được chọn,
     * sắp xếp theo số SKU khớp giảm dần để giao diện ưu tiên hiển thị đầu dropdown.
     */
    private List<CandidateSupplier> candidateSuppliers;

    /**
     * Danh sách dòng SKU đã được làm giàu thông tin tồn kho, hàng đang về, số lượng gợi ý và NCC cung cấp.
     */
    private List<PrefillItem> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CandidateSupplier {
        private UUID supplierId;
        private String supplierCode;
        private String supplierName;
        private int matchedSkuCount;
        private boolean suppliesAllSelected;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ItemSupplierOption {
        private String priceSource;
        private UUID supplierId;
        private String supplierCode;
        private String supplierName;
        private BigDecimal lastSupplyPrice;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PrefillItem {
        private BigDecimal referenceCost;
        private boolean singleVariant;
        private UUID variantId;
        private UUID productId;
        private String sku;
        private String productName;
        private String unit;
        private boolean active;
        private BigDecimal onHandQty;
        private BigDecimal reservedQty;
        private BigDecimal availableQty;
        private BigDecimal minimumQty;
        private BigDecimal maximumQty;
        private BigDecimal incomingQty;
        private BigDecimal suggestedQty;
        private boolean alreadyCoveredByIncoming;
        private BigDecimal lastSupplyPrice;
        private List<ItemSupplierOption> supplierOptions;
    }
}
