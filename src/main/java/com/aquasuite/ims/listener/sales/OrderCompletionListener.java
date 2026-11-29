package com.aquasuite.ims.listener.sales;

import com.aquasuite.ims.event.fulfillment.DeliveryCompleted;
import com.aquasuite.ims.event.sales.OrderPaymentRecorded;
import com.aquasuite.ims.service.sales.impl.SalesOrderCompletionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderCompletionListener {
    private final SalesOrderCompletionService completion;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void delivered(DeliveryCompleted event) {
        complete(event.orderId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void paid(OrderPaymentRecorded event) {
        complete(event.orderId());
    }

    private void complete(java.util.UUID orderId) {
        try {
            completion.completeIfEligible(orderId);
        } catch (RuntimeException failure) {
            // The source operation has already committed; do not report it as failed or remove its photos.
            log.error("Automatic completion failed for order {}; retry on a later payment/delivery event or complete manually",
                    orderId, failure);
        }
    }
}
