package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.purchasing.ContractAmendmentField;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateContractAmendmentRequest {

    @NotNull(message = "Version không được để trống")
    private Integer version;

    @NotNull(message = "Trường phụ lục không được để trống")
    private ContractAmendmentField fieldName;

    /** Bắt buộc khi fieldName = ITEM_CONTRACT_QTY */
    private UUID supplierContractItemId;

    private LocalDate newEffectiveTo;

    @DecimalMin(value = "0.01", message = "Hạn mức tổng tiền mới phải > 0")
    @Digits(integer = 13, fraction = 2)
    private BigDecimal newMaxTotalAmount;

    @DecimalMin(value = "0.01", message = "Số lượng cam kết mới phải > 0")
    @Digits(integer = 10, fraction = 2)
    private BigDecimal newContractQty;

    @NotBlank(message = "Lý do lập phụ lục không được để trống")
    private String reason;
}
