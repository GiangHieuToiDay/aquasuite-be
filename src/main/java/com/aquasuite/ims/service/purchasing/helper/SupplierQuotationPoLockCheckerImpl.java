package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class SupplierQuotationPoLockCheckerImpl implements SupplierQuotationPoLockChecker {

    private static final List<PurchaseOrderStatus> LOCKING_STATUSES = List.of(
            PurchaseOrderStatus.CONFIRMED,
            PurchaseOrderStatus.PARTIALLY_RECEIVED,
            PurchaseOrderStatus.COMPLETED
    );

    private final PurchaseOrderRepository purchaseOrderRepository;

    @Override
    public boolean hasConfirmedOrLaterPo(UUID supplierQuotationId) {
        if (supplierQuotationId == null) {
            return false;
        }
        return purchaseOrderRepository.existsBySupplierQuotationIdAndStatusIn(
                supplierQuotationId, LOCKING_STATUSES);
    }
}
