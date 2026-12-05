package com.aquasuite.ims.dto.finance.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ApproveSupplierDiscrepancyRequest(
        @NotBlank(message = "Bắt buộc nhập lý do giải trình khi phê duyệt ngoại lệ chênh lệch 3 chiều")
        @Size(max = 2000, message = "Lý do giải trình không được vượt quá 2000 ký tự")
        String approvalNote
) {}
