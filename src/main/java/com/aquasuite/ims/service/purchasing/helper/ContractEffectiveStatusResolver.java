package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Tính trạng thái hiệu lực động của hợp đồng nguyên tắc theo ngày hiện tại (không lưu cứng trong DB).
 */
@Component
public class ContractEffectiveStatusResolver {

    public SupplierContractEffectiveStatus resolve(SupplierContract contract, LocalDate today) {
        if (contract == null || contract.getStatus() == null) {
            return SupplierContractEffectiveStatus.DRAFT;
        }
        SupplierContractStatus status = contract.getStatus();
        return switch (status) {
            case DRAFT -> SupplierContractEffectiveStatus.DRAFT;
            case TERMINATED -> SupplierContractEffectiveStatus.TERMINATED;
            case ARCHIVED -> SupplierContractEffectiveStatus.ARCHIVED;
            case ACTIVE -> {
                LocalDate ref = today != null ? today : LocalDate.now();
                if (contract.getEffectiveFrom() != null && contract.getEffectiveFrom().isAfter(ref)) {
                    yield SupplierContractEffectiveStatus.NOT_YET_EFFECTIVE;
                }
                if (contract.getEffectiveTo() != null && contract.getEffectiveTo().isBefore(ref)) {
                    yield SupplierContractEffectiveStatus.EXPIRED;
                }
                yield SupplierContractEffectiveStatus.EFFECTIVE;
            }
        };
    }

    public boolean isEffectiveOn(SupplierContract contract, LocalDate today) {
        return resolve(contract, today) == SupplierContractEffectiveStatus.EFFECTIVE;
    }
}
