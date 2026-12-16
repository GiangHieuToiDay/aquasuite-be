package com.aquasuite.ims.dto.sales.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * Payload gửi thông tin và bản thể hiện Hóa đơn điện tử qua email cho khách hàng.
 */
public record SendElectronicInvoiceEmailRequest(
        @Email(message = "Địa chỉ email người nhận không đúng định dạng")
        @Size(max = 320, message = "Email người nhận tối đa 320 ký tự")
        String recipientEmail,
        @Size(max = 1000, message = "Lời nhắn đính kèm tối đa 1000 ký tự")
        String customMessage
) {
}
