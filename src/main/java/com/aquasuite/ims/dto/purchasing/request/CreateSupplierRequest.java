package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateSupplierRequest(
        @NotBlank(message = "Mã nhà cung cấp không được để trống")
        @Size(max = 50, message = "Mã nhà cung cấp không được vượt quá 50 ký tự")
        String supplierCode,

        @NotBlank(message = "Tên nhà cung cấp không được để trống")
        @Size(max = 255, message = "Tên nhà cung cấp không được vượt quá 255 ký tự")
        String supplierName,

        @Size(max = 150, message = "Tên người liên hệ không được vượt quá 150 ký tự")
        String contactName,

        @Size(max = 30, message = "Số điện thoại không được vượt quá 30 ký tự")
        String phone,

        @Email(message = "Email không đúng định dạng")
        @Size(max = 150, message = "Email không được vượt quá 150 ký tự")
        String email,

        @Size(max = 2000, message = "Địa chỉ không được vượt quá 2000 ký tự")
        String address,

        @Size(max = 50, message = "Mã số thuế không được vượt quá 50 ký tự")
        String taxCode
) {}
