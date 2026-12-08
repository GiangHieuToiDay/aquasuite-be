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
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateRfqRequest {

    @NotNull(message = "Nhà cung cấp không được để trống")
    private UUID supplierId;

    private String note;

    /** Cho phép nhân viên tùy chỉnh tin nhắn Zalo trước khi lưu; nếu để trống BE tự sinh theo mẫu. */
    private String messageText;

    /** Nếu true: tạo và chuyển ngay sang trạng thái SENT (sau khi người dùng bấm 'Sao chép & Đánh dấu đã gửi'). */
    private boolean markSent;

    @Valid
    @NotEmpty(message = "Danh sách sản phẩm yêu cầu báo giá không được để trống")
    private List<RfqItemInput> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RfqItemInput {
        @NotNull(message = "SKU không được để trống")
        private UUID variantId;

        @NotNull(message = "Số lượng không được để trống")
        @DecimalMin(value = "0.01", message = "Số lượng phải lớn hơn 0")
        private BigDecimal quantity;

        private String note;
    }
}
