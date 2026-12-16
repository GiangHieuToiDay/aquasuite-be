package com.aquasuite.ims.dto.finance.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConfirmVoucherPaidRequest {

    @Size(max = 100, message = "Số tham chiếu ngân hàng tối đa 100 ký tự")
    String bankReferenceNo;

    LocalDate paidDate;
}
