package com.aquasuite.ims.dto.purchasing.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierContractActionRequest {
    private Integer version;
    private String reason;
    private String contractNo;
    private LocalDate signedDate;
}
