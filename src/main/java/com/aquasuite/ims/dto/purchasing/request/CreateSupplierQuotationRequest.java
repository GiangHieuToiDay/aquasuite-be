package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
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
public class CreateSupplierQuotationRequest {

    @NotNull(message = "Nhà cung cấp không được để trống")
    private UUID supplierId;

    private UUID rfqId;

    private String supplierQuoteNo;

    @NotNull(message = "Ngày báo giá không được để trống")
    private LocalDate quotationDate;

    private LocalDate validUntil;

    @Builder.Default
    private String currency = "VND";

    private boolean priceIncludesVat;

    @DecimalMin(value = "0.00", message = "Thuế suất VAT phải >= 0")
    @DecimalMax(value = "100.00", message = "Thuế suất VAT phải <= 100")
    private BigDecimal vatRate;

    private String paymentTerms;

    @Min(value = 0, message = "Lead time phải >= 0")
    private Integer leadTimeDays;

    private String deliveryTerms;

    private String note;

    @Valid
    @NotEmpty(message = "Báo giá phải có ít nhất 1 dòng sản phẩm")
    private List<SupplierQuotationItemInput> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupplierQuotationItemInput {
        private UUID rfqItemId;
        private UUID variantId;
        private String supplierItemCode;

        @NotBlank(message = "Tên hàng theo báo giá NCC không được để trống")
        private String supplierItemName;

        @NotBlank(message = "Đơn vị tính của NCC không được để trống")
        private String uom;

        @NotNull(message = "Hệ số quy đổi không được để trống")
        @DecimalMin(value = "0.0001", message = "Hệ số quy đổi phải > 0")
        @Digits(integer = 8, fraction = 4)
        @Builder.Default
        private BigDecimal conversionFactor = BigDecimal.ONE;

        @NotNull(message = "Số lượng tối thiểu (MOQ) không được để trống")
        @DecimalMin(value = "0.01", message = "MOQ phải > 0")
        @Digits(integer = 10, fraction = 2)
        @Builder.Default
        private BigDecimal minQty = BigDecimal.ONE;

        @NotNull(message = "Đơn giá không được để trống")
        @DecimalMin(value = "0.0000", message = "Đơn giá phải >= 0")
        @Digits(integer = 11, fraction = 4)
        private BigDecimal unitPrice;

        @Min(value = 0, message = "Lead time dòng phải >= 0")
        private Integer leadTimeDays;

        private String note;
    }
}
