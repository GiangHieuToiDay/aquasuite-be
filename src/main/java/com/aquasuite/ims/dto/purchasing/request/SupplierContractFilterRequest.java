package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.purchasing.ContractAlertType;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierContractFilterRequest {
    private String search;
    private UUID supplierId;
    private SupplierContractEffectiveStatus effectiveStatus;
    private ContractCommitmentType commitmentType;
    private ContractAlertType alertType;
    private Integer expiringWithinDays;
    @Builder.Default
    private int page = 0;
    @Builder.Default
    private int size = 20;
}
