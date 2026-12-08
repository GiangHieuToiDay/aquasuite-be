package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateRfqRequest {

    @NotNull(message = "Version không được để trống để kiểm tra xung đột dữ liệu")
    private Integer version;

    private String note;

    /** Nếu truyền khác blank thì cập nhật tin nhắn Zalo; nếu để trống BE tự sinh lại từ items mới. */
    private String messageText;

    @Valid
    @NotEmpty(message = "Danh sách sản phẩm yêu cầu báo giá không được để trống")
    private List<CreateRfqRequest.RfqItemInput> items;
}
