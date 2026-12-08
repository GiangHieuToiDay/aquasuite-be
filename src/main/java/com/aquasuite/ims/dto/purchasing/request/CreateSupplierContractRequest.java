package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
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
public class CreateSupplierContractRequest {

    @NotNull(message = "Nhà cung cấp không được để trống")
    private UUID supplierId;

    private String contractNo;

    private LocalDate signedDate;

    @NotNull(message = "Ngày bắt đầu hiệu lực không được để trống")
    private LocalDate effectiveFrom;

    @NotNull(message = "Ngày hết hiệu lực không được để trống")
    private LocalDate effectiveTo;

    @Builder.Default
    private ContractCommitmentType commitmentType = ContractCommitmentType.NONE;

    @Builder.Default
    private ContractPaymentType paymentType = ContractPaymentType.NET_DAYS;

    @Min(value = 0, message = "Số ngày thanh toán phải >= 0")
    private Integer paymentDays;

    private LocalDate paymentDueDate;

    private String paymentNote;

    @Builder.Default
    private String currency = "VND";

    private boolean priceIncludesVat;

    @DecimalMin(value = "0.00", message = "Thuế suất VAT phải >= 0")
    @DecimalMax(value = "100.00", message = "Thuế suất VAT phải <= 100")
    private BigDecimal vatRate;

    @DecimalMin(value = "0.01", message = "Hạn mức tổng tiền phải > 0")
    @Digits(integer = 13, fraction = 2)
    private BigDecimal maxTotalAmount;

    private String deliveryTerms;

    private String note;

    @Valid
    @NotEmpty(message = "Hợp đồng phải có ít nhất 1 dòng sản phẩm")
    private List<ContractItemInput> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ContractItemInput {
        @NotNull(message = "SKU nội bộ không được để trống")
        private UUID variantId;

        private String supplierItemCode;
        private String supplierItemName;

        @NotBlank(message = "Đơn vị tính NCC không được để trống")
        private String uom;

        @NotNull(message = "Hệ số quy đổi không được để trống")
        @DecimalMin(value = "0.0001", message = "Hệ số quy đổi phải > 0")
        @Digits(integer = 8, fraction = 4)
        @Builder.Default
        private BigDecimal conversionFactor = BigDecimal.ONE;

        @NotNull(message = "Đơn giá không được để trống")
        @DecimalMin(value = "0.0000", message = "Đơn giá phải >= 0")
        @Digits(integer = 11, fraction = 4)
        private BigDecimal unitPrice;

        @DecimalMin(value = "0.01", message = "Số lượng cam kết/hạn mức phải > 0")
        @Digits(integer = 10, fraction = 2)
        private BigDecimal contractQty;

        private String note;
    }
}
