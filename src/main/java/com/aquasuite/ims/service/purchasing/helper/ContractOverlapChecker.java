package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Chống chồng chéo hai hợp đồng ACTIVE của cùng nhà cung cấp có cùng SKU trùng khoảng hiệu lực.
 * Sử dụng pg_advisory_xact_lock theo supplierId trong transaction kích hoạt/gia hạn.
 */
@Component
@RequiredArgsConstructor
public class ContractOverlapChecker {

    private final SupplierContractRepository contractRepository;

    public void assertNoOverlap(
            SupplierContract contract,
            LocalDate effectiveFrom,
            LocalDate effectiveTo) {
        if (contract == null || contract.getSupplierId() == null) {
            return;
        }
        contractRepository.lockAdvisoryGate("supplier-contract:" + contract.getSupplierId());

        Set<UUID> targetVariants = contract.getItems() == null
                ? Set.of()
                : contract.getItems().stream()
                        .map(SupplierContractItem::getVariantId)
                        .collect(Collectors.toSet());
        if (targetVariants.isEmpty()) {
            return;
        }

        List<SupplierContract> candidates = contractRepository.findOverlappingActiveContracts(
                contract.getSupplierId(),
                effectiveFrom,
                effectiveTo,
                contract.getSupplierContractId(),
                contract.getPreviousContractId());

        for (SupplierContract other : candidates) {
            if (other.getItems() == null) {
                continue;
            }
            boolean hasSharedVariant = other.getItems().stream()
                    .anyMatch(item -> targetVariants.contains(item.getVariantId()));
            if (hasSharedVariant) {
                throw new AppException(PurchasingErrorCode.SC_OVERLAP_ACTIVE_CONTRACT, other.getContractCode());
            }
        }
    }
}
