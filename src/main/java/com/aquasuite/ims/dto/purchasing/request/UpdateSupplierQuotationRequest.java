package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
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
public class UpdateSupplierQuotationRequest {

    @NotNull(message = "Version không được để trống để kiểm tra xung đột")
    private Integer version;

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
    private List<CreateSupplierQuotationRequest.SupplierQuotationItemInput> items;
}
