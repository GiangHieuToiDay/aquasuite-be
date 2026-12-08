package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSupplierContractRequest {

    @NotNull(message = "Version không được để trống")
    private Integer version;

    private String contractNo;

    private LocalDate signedDate;

    @NotNull(message = "Ngày bắt đầu hiệu lực không được để trống")
    private LocalDate effectiveFrom;

    @NotNull(message = "Ngày hết hiệu lực không được để trống")
    private LocalDate effectiveTo;

    @NotNull(message = "Loại cam kết không được để trống")
    private ContractCommitmentType commitmentType;

    @NotNull(message = "Điều khoản thanh toán không được để trống")
    private ContractPaymentType paymentType;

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
    private List<CreateSupplierContractRequest.ContractItemInput> items;
}
