package com.aquasuite.ims.dto.sales.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateOrderModificationRequest {

    @NotNull(message = "Vui lòng chọn đơn hàng.")
    private UUID orderId;

    @NotBlank(message = "Vui lòng chọn loại yêu cầu.")
    @Size(max = 50, message = "Loại yêu cầu không hợp lệ.")
    private String requestType;

    @NotBlank(message = "Vui lòng nhập lý do yêu cầu.")
    @Size(max = 1000, message = "Lý do yêu cầu không được vượt quá 1000 ký tự.")
    private String customerReason;

    @Size(max = 500, message = "Địa chỉ giao hàng không được vượt quá 500 ký tự.")
    private String requestedDeliveryAddress;

    @Size(max = 200, message = "Mỗi yêu cầu được thay đổi tối đa 200 dòng hàng.")
    private List<@NotNull(message = "Dòng hàng thay đổi không được để trống.") @Valid CreateOrderModificationItemRequest> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateOrderModificationItemRequest {
        @NotNull(message = "Vui lòng chọn dòng hàng cần thay đổi.")
        private UUID orderItemId;

        @NotBlank(message = "Vui lòng chọn thao tác cho dòng hàng.")
        @Size(max = 50, message = "Thao tác thay đổi dòng hàng không hợp lệ.")
        private String changeAction;

        @DecimalMin(value = "0.01", message = "Số lượng yêu cầu phải lớn hơn 0")
        @Digits(integer = 10, fraction = 2, message = "Số lượng yêu cầu tối đa 10 chữ số nguyên và 2 chữ số thập phân")
        private BigDecimal requestedQuantity;

        private UUID requestedVariantId;
    }
}
