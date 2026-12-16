package com.aquasuite.ims.dto.purchasing.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record UpsertSupplierProductRequest(
        @NotNull(message = "Vui lòng chọn sản phẩm")
        UUID productId,

        @Size(max = 100, message = "Mã SKU nhà cung cấp không được vượt quá 100 ký tự")
        String supplierSku,

        @DecimalMin(value = "0.00", message = "Giá nhập gần nhất phải lớn hơn hoặc bằng 0")
        @Digits(integer = 13, fraction = 2, message = "Giá nhập gần nhất không hợp lệ")
        BigDecimal lastSupplyPrice
) {}
