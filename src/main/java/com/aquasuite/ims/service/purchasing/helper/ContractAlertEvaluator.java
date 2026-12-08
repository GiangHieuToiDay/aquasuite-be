package com.aquasuite.ims.service.purchasing.helper;

import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.purchasing.ContractAlertType;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Đánh giá các điều kiện cảnh báo hợp đồng nguyên tắc dựa trên cấu hình ngưỡng:
 * sắp hết hạn, cam kết lấy hàng bị chậm tiến độ, hoặc tiêu thụ gần chạm trần.
 */
@Component
public class ContractAlertEvaluator {

    private final int expiringDays;
    private final int committedBehindDays;
    private final BigDecimal committedBehindPercent;
    private final BigDecimal capNearPercent;

    public ContractAlertEvaluator() {
        this(30, 60, new BigDecimal("80"), new BigDecimal("80"));
    }

    @Autowired
    public ContractAlertEvaluator(
            @Value("${aquasuite.purchasing.contract.expiring-days:30}") int expiringDays,
            @Value("${aquasuite.purchasing.contract.committed-behind-days:60}") int committedBehindDays,
            @Value("${aquasuite.purchasing.contract.committed-behind-percent:80}") BigDecimal committedBehindPercent,
            @Value("${aquasuite.purchasing.contract.cap-near-percent:80}") BigDecimal capNearPercent) {
        this.expiringDays = expiringDays;
        this.committedBehindDays = committedBehindDays;
        this.committedBehindPercent = committedBehindPercent != null ? committedBehindPercent : new BigDecimal("80");
        this.capNearPercent = capNearPercent != null ? capNearPercent : new BigDecimal("80");
    }

    public record AlertEvaluation(
            long daysRemaining,
            BigDecimal valueProgressPercent,
            BigDecimal maxSkuProgressPercent,
            List<ContractAlertType> alertTypes,
            List<String> messages
    ) {
        public boolean hasAlerts() {
            return !alertTypes.isEmpty();
        }
    }

    public AlertEvaluation evaluate(
            SupplierContract contract,
            ContractUsageQuery.ContractConsumptionSnapshot snap,
            LocalDate today) {
        if (contract == null
                || contract.getStatus() != SupplierContractStatus.ACTIVE
                || contract.getEffectiveFrom() == null
                || contract.getEffectiveTo() == null
                || today.isBefore(contract.getEffectiveFrom())
                || today.isAfter(contract.getEffectiveTo())) {
            return new AlertEvaluation(0L, null, null, List.of(), List.of());
        }

        long daysRemaining = ChronoUnit.DAYS.between(today, contract.getEffectiveTo());
        BigDecimal valuePct = snap != null ? snap.valueProgressPercent() : null;
        BigDecimal maxSkuPct = computeMaxSkuProgress(contract, snap);

        List<ContractAlertType> types = new ArrayList<>();
        List<String> messages = new ArrayList<>();

        if (daysRemaining <= expiringDays) {
            types.add(ContractAlertType.EXPIRING_SOON);
            messages.add(daysRemaining == 0
                    ? "Hợp đồng hết hạn hôm nay"
                    : String.format("Sắp hết hạn sau %d ngày", daysRemaining));
        }

        if (contract.getCommitmentType() == ContractCommitmentType.COMMITTED
                && daysRemaining <= committedBehindDays
                && valuePct != null
                && valuePct.compareTo(committedBehindPercent) < 0) {
            types.add(ContractAlertType.COMMITTED_BEHIND);
            messages.add(String.format("Cam kết lấy hàng mới đạt %s%% (còn %d ngày)",
                    valuePct.stripTrailingZeros().toPlainString(), daysRemaining));
        }

        boolean valueNearCap = valuePct != null
                && contract.getMaxTotalAmount() != null
                && valuePct.compareTo(capNearPercent) >= 0;
        boolean skuNearCap = maxSkuPct != null && maxSkuPct.compareTo(capNearPercent) >= 0;
        if (valueNearCap || skuNearCap) {
            types.add(ContractAlertType.CAP_NEAR_LIMIT);
            BigDecimal peak = valueNearCap && skuNearCap
                    ? valuePct.max(maxSkuPct)
                    : (valueNearCap ? valuePct : maxSkuPct);
            messages.add(String.format("Đã tiêu thụ %s%% hạn mức hợp đồng",
                    peak.stripTrailingZeros().toPlainString()));
        }

        return new AlertEvaluation(daysRemaining, valuePct, maxSkuPct, types, messages);
    }

    private BigDecimal computeMaxSkuProgress(
            SupplierContract contract,
            ContractUsageQuery.ContractConsumptionSnapshot snap) {
        if (contract.getItems() == null || snap == null) {
            return null;
        }
        BigDecimal maxPct = null;
        for (SupplierContractItem item : contract.getItems()) {
            if (item.getContractQty() == null || item.getContractQty().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal consumed = snap.consumedQtyByVariant()
                    .getOrDefault(item.getVariantId(), BigDecimal.ZERO);
            BigDecimal pct = consumed.multiply(BigDecimal.valueOf(100))
                    .divide(item.getContractQty(), 2, RoundingMode.HALF_UP);
            if (maxPct == null || pct.compareTo(maxPct) > 0) {
                maxPct = pct;
            }
        }
        return maxPct;
    }
}
