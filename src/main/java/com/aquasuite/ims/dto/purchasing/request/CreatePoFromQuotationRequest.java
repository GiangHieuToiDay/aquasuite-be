package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePoFromQuotationRequest {

    @NotNull(message = "Báo giá NCC không được để trống")
    private UUID supplierQuotationId;

    @Builder.Default
    private String warehouseCode = "WH_MAIN";

    private LocalDate expectedDate;

    private String note;

    /** Danh sách (variantId, quantity) muốn đặt; nếu để trống sẽ tự lấy theo các dòng đã map SKU từ báo giá/RFQ. */
    @Valid
    private List<PoQuotationLineRequest> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PoQuotationLineRequest {
        @NotNull
        private UUID variantId;

        @NotNull
        @DecimalMin(value = "0.01", message = "Số lượng đặt phải > 0")
        private BigDecimal quantity;

        private String note;
    }
}
