package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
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
public class CreatePoFromContractRequest {

    @NotNull(message = "Hợp đồng nguyên tắc không được để trống")
    private UUID supplierContractId;

    @Builder.Default
    private String warehouseCode = "WH_MAIN";

    private LocalDate expectedDate;

    private String note;

    @Valid
    @NotEmpty(message = "Phải chọn ít nhất một dòng hàng từ hợp đồng")
    private List<PoContractLineRequest> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PoContractLineRequest {
        @NotNull(message = "SKU không được để trống")
        private UUID variantId;

        @NotNull(message = "Số lượng đặt không được để trống")
        @DecimalMin(value = "0.01", message = "Số lượng đặt phải > 0")
        private BigDecimal quantity;

        private String note;
    }
}
