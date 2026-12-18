package com.aquasuite.ims.dto.sales.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.aquasuite.ims.dto.sales.request.CreateOrderModificationRequest.CreateOrderModificationItemRequest;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateCustomerOrderModificationRequest {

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
}
