package com.aquasuite.ims.service.catalog.impl;

import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.event.catalog.ProductVariantChangedEvent;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.catalog.CatalogVariantErrorCode;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.service.catalog.VariantCostService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VariantCostServiceImpl implements VariantCostService {

    private static final int COST_SCALE = 2;

    private final ProductVariantRepository variantRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForReceipt(Collection<UUID> variantIds) {
        variantIds.stream().distinct().sorted().forEach(variantRepository::findByVariantIdForUpdate);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyReceiptCost(UUID variantId, BigDecimal onHandBefore, BigDecimal receivedQty,
                                 BigDecimal unitCost, String receiptCode, UUID actorId) {
        if (unitCost == null || unitCost.signum() <= 0) {
            return;
        }
        ProductVariant variant = variantRepository.findByVariantIdForUpdate(variantId)
                .orElseThrow(() -> new AppException(CatalogVariantErrorCode.VARIANT_NOT_FOUND));
        BigDecimal oldCost = variant.getCostPrice();
        BigDecimal newCost = weightedAverage(onHandBefore, oldCost, receivedQty, unitCost);
        if (oldCost != null && oldCost.compareTo(newCost) == 0) {
            return;
        }
        variant.setCostPrice(newCost);
        variantRepository.save(variant);
        eventPublisher.publishEvent(new ProductVariantChangedEvent(actorId, variantId, "UPDATED",
                snapshot(variant, oldCost), snapshot(variant, newCost),
                "Nhập kho theo phiếu " + receiptCode + ", tính lại giá vốn bình quân"));
    }

    private static BigDecimal weightedAverage(BigDecimal onHandBefore, BigDecimal oldCost,
                                              BigDecimal receivedQty, BigDecimal unitCost) {
        boolean hasOldStock = onHandBefore != null && onHandBefore.signum() > 0;
        boolean hasOldCost = oldCost != null && oldCost.signum() > 0;
        if (!hasOldStock || !hasOldCost) {
            return unitCost.setScale(COST_SCALE, RoundingMode.HALF_UP);
        }
        return onHandBefore.multiply(oldCost).add(receivedQty.multiply(unitCost))
                .divide(onHandBefore.add(receivedQty), COST_SCALE, RoundingMode.HALF_UP);
    }

    private static Map<String, Object> snapshot(ProductVariant variant, BigDecimal costPrice) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sku", variant.getSku());
        data.put("variantName", variant.getVariantName());
        data.put("status", variant.getStatus().name());
        data.put("costPrice", costPrice);
        data.put("sellingPrice", variant.getSellingPrice());
        data.put("productId", variant.getProductId());
        return data;
    }
}
