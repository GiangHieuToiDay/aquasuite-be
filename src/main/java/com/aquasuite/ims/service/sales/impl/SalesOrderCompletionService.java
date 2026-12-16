package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.enums.sales.OrderModificationRequestStatus;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.OrderItemRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestRepository;
import com.aquasuite.ims.service.finance.PaymentService;
import com.aquasuite.ims.service.fulfillment.DeliveryProgressQuery;
import com.aquasuite.ims.service.sales.SalesInvoiceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Automatic completion policy, separate from the existing invoice/dispatch lifecycle. */
@Service
@RequiredArgsConstructor
@Slf4j
public class SalesOrderCompletionService {
    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OrderModificationRequestRepository changes;
    private final SalesInvoiceService invoices;
    private final PaymentService payments;
    private final DeliveryProgressQuery deliveries;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void completeIfEligible(UUID orderId) {
        if (orderId == null) return;
        var candidate = orders.findByIdForUpdate(orderId);
        if (candidate.isEmpty()) return;
        var order = candidate.get();
        if (!"PROCESSING".equalsIgnoreCase(order.getOrderStatus())
                || !"PAID".equalsIgnoreCase(order.getPaymentStatus())
                || !invoices.areAllActiveInvoicesIssued(orderId)) return;
        if (changes.existsByOrderIdAndRequestStatusIn(orderId,List.of(
                OrderModificationRequestStatus.PENDING_REVIEW,OrderModificationRequestStatus.PENDING_CANCEL))) return;
        var ordered = items.findByOrderId(orderId);
        if (ordered.isEmpty()) return;
        var delivered = deliveries.deliveredQuantities(orderId);
        if (ordered.stream().anyMatch(line -> delivered.getOrDefault(line.getOrderItemId(),BigDecimal.ZERO)
                .compareTo(line.getQuantity()) < 0)) return;
        var payment = payments.getOrderReceivable(orderId);
        if (payment.isEmpty() || order.getTotalAmount() == null || order.getTotalAmount().signum() <= 0
                || payment.get().verifiedPaid().compareTo(order.getTotalAmount()) < 0) return;
        order.setOrderStatus("COMPLETED");
        order.setUpdatedAt(OffsetDateTime.now());
        orders.save(order);
        log.info("Order {} auto-marked COMPLETED after full delivery and verified payment",order.getOrderCode());
    }
}
