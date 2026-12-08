package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tính toán động mức tiêu thụ của hợp đồng nguyên tắc dựa trên các PO phát sinh:
 * <ul>
 *   <li>CONFIRMED / PARTIALLY_RECEIVED: tính theo {@code quantityOrdered}</li>
 *   <li>COMPLETED (kể cả đóng thiếu): tính theo {@code quantityReceived}</li>
 *   <li>DRAFT / CANCELLED: 0</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class ContractUsageQuery {

    private final PurchaseOrderRepository purchaseOrderRepository;

    public record PoConsumptionRow(
            UUID purchaseOrderId,
            String poCode,
            PurchaseOrderStatus status,
            BigDecimal countedAmount
    ) {
    }

    public record ContractConsumptionSnapshot(
            Map<UUID, BigDecimal> consumedQtyByVariant,
            BigDecimal consumedAmount,
            BigDecimal contractValue,
            BigDecimal valueProgressPercent,
            List<PoConsumptionRow> purchaseOrders
    ) {
    }

    public ContractConsumptionSnapshot computeConsumption(SupplierContract contract) {
        List<PurchaseOrder> pos = purchaseOrderRepository
                .findBySupplierContractIdOrderByCreatedAtDesc(contract.getSupplierContractId());
        return computeFromOrders(contract, pos);
    }

    public Map<UUID, ContractConsumptionSnapshot> computeConsumptionBatch(List<SupplierContract> contracts) {
        if (contracts == null || contracts.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = contracts.stream().map(SupplierContract::getSupplierContractId).toList();
        List<PurchaseOrder> allPos = purchaseOrderRepository.findBySupplierContractIdIn(ids);
        Map<UUID, List<PurchaseOrder>> byContract = new HashMap<>();
        if (allPos != null) {
            for (PurchaseOrder po : allPos) {
                if (po.getSupplierContractId() != null) {
                    byContract.computeIfAbsent(po.getSupplierContractId(), k -> new ArrayList<>()).add(po);
                }
            }
        }
        Map<UUID, ContractConsumptionSnapshot> result = new HashMap<>();
        for (SupplierContract c : contracts) {
            result.put(
                    c.getSupplierContractId(),
                    computeFromOrders(c, byContract.getOrDefault(c.getSupplierContractId(), List.of())));
        }
        return result;
    }

    public ContractConsumptionSnapshot computeFromOrders(
            SupplierContract contract,
            List<PurchaseOrder> orders) {
        Map<UUID, BigDecimal> qtyByVariant = new HashMap<>();
        BigDecimal totalConsumedAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<PoConsumptionRow> poRows = new ArrayList<>();

        if (orders != null) {
            for (PurchaseOrder po : orders) {
                BigDecimal poAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                boolean isOpen = po.getStatus() == PurchaseOrderStatus.CONFIRMED
                        || po.getStatus() == PurchaseOrderStatus.PARTIALLY_RECEIVED;
                boolean isCompleted = po.getStatus() == PurchaseOrderStatus.COMPLETED;

                if ((isOpen || isCompleted) && po.getItems() != null) {
                    for (PurchaseOrderItem item : po.getItems()) {
                        BigDecimal qty = isOpen
                                ? (item.getQuantityOrdered() != null ? item.getQuantityOrdered() : BigDecimal.ZERO)
                                : (item.getQuantityReceived() != null ? item.getQuantityReceived() : BigDecimal.ZERO);
                        if (qty.compareTo(BigDecimal.ZERO) <= 0) {
                            continue;
                        }
                        qtyByVariant.merge(item.getVariantId(), qty, BigDecimal::add);
                        BigDecimal unitCost = item.getUnitCost() != null ? item.getUnitCost() : BigDecimal.ZERO;
                        BigDecimal lineAmt = PriceConversion.roundLineAmount(qty, unitCost);
                        poAmount = poAmount.add(lineAmt);
                    }
                    totalConsumedAmount = totalConsumedAmount.add(poAmount);
                }

                poRows.add(new PoConsumptionRow(
                        po.getPurchaseOrderId(),
                        po.getPoCode(),
                        po.getStatus(),
                        poAmount));
            }
        }

        BigDecimal contractValue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        boolean hasAllContractQty = contract.getItems() != null && !contract.getItems().isEmpty();
        if (hasAllContractQty) {
            for (SupplierContractItem item : contract.getItems()) {
                if (item.getContractQty() == null || item.getContractQty().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal baseUnitCost = PriceConversion.toBaseUnitCost(
                        item.getUnitPrice(),
                        item.getConversionFactor(),
                        contract.isPriceIncludesVat(),
                        contract.getVatRate());
                contractValue = contractValue.add(PriceConversion.roundLineAmount(item.getContractQty(), baseUnitCost));
            }
        }

        BigDecimal progressPercent = null;
        BigDecimal denominator = contractValue.compareTo(BigDecimal.ZERO) > 0
                ? contractValue
                : contract.getMaxTotalAmount();
        if (denominator != null && denominator.compareTo(BigDecimal.ZERO) > 0) {
            progressPercent = totalConsumedAmount
                    .multiply(BigDecimal.valueOf(100))
                    .divide(denominator, 2, RoundingMode.HALF_UP);
        }

        return new ContractConsumptionSnapshot(
                qtyByVariant,
                totalConsumedAmount,
                contractValue,
                progressPercent,
                poRows);
    }
}
