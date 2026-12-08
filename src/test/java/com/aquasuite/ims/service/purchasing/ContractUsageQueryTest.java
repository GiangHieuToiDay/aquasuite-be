package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class ContractUsageQueryTest {

    private final ContractUsageQuery usageQuery =
            new ContractUsageQuery(mock(PurchaseOrderRepository.class));

    @Test
    @DisplayName("Tính đúng mức tiêu thụ: CONFIRMED lấy ordered, COMPLETED đóng thiếu lấy received, DRAFT/CANCELLED = 0")
    void computesConsumedQtyAndAmountAcrossStatuses() {
        UUID contractId = UUID.randomUUID();
        UUID sku1 = UUID.randomUUID();
        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(contractId)
                .commitmentType(ContractCommitmentType.COMMITTED)
                .priceIncludesVat(false)
                .items(List.of(SupplierContractItem.builder()
                        .supplierContractItemId(UUID.randomUUID())
                        .variantId(sku1)
                        .uom("cái")
                        .conversionFactor(BigDecimal.ONE)
                        .unitPrice(new BigDecimal("100000.0000"))
                        .contractQty(new BigDecimal("100"))
                        .build()))
                .build();

        // PO 1 COMPLETED (đóng thiếu: đặt 40 nhưng chỉ nhận 25) -> tính 25
        PurchaseOrder poCompleted = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-1")
                .status(PurchaseOrderStatus.COMPLETED)
                .items(List.of(PurchaseOrderItem.builder()
                        .variantId(sku1)
                        .quantityOrdered(new BigDecimal("40"))
                        .quantityReceived(new BigDecimal("25"))
                        .unitCost(new BigDecimal("100000.0000"))
                        .build()))
                .build();

        // PO 2 CONFIRMED (đặt 15, chưa nhận) -> tính 15
        PurchaseOrder poConfirmed = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-2")
                .status(PurchaseOrderStatus.CONFIRMED)
                .items(List.of(PurchaseOrderItem.builder()
                        .variantId(sku1)
                        .quantityOrdered(new BigDecimal("15"))
                        .quantityReceived(BigDecimal.ZERO)
                        .unitCost(new BigDecimal("100000.0000"))
                        .build()))
                .build();

        // PO 3 DRAFT (đặt 30) & PO 4 CANCELLED (đặt 20) -> không tính
        PurchaseOrder poDraft = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-3")
                .status(PurchaseOrderStatus.DRAFT)
                .items(List.of(PurchaseOrderItem.builder()
                        .variantId(sku1)
                        .quantityOrdered(new BigDecimal("30"))
                        .quantityReceived(BigDecimal.ZERO)
                        .unitCost(new BigDecimal("100000.0000"))
                        .build()))
                .build();
        PurchaseOrder poCancelled = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-4")
                .status(PurchaseOrderStatus.CANCELLED)
                .items(List.of(PurchaseOrderItem.builder()
                        .variantId(sku1)
                        .quantityOrdered(new BigDecimal("20"))
                        .quantityReceived(BigDecimal.ZERO)
                        .unitCost(new BigDecimal("100000.0000"))
                        .build()))
                .build();

        ContractUsageQuery.ContractConsumptionSnapshot snap = usageQuery.computeFromOrders(
                contract, List.of(poCompleted, poConfirmed, poDraft, poCancelled));

        assertEquals(0, new BigDecimal("40").compareTo(snap.consumedQtyByVariant().get(sku1)));
        assertEquals(new BigDecimal("4000000.00"), snap.consumedAmount());
        assertEquals(new BigDecimal("10000000.00"), snap.contractValue());
        assertEquals(new BigDecimal("40.00"), snap.valueProgressPercent());
    }
}
