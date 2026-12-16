package com.aquasuite.ims.service.sales;

import com.aquasuite.ims.dto.finance.response.OrderReceivableView;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.repository.sales.*;
import com.aquasuite.ims.service.finance.PaymentService;
import com.aquasuite.ims.service.fulfillment.DeliveryProgressQuery;
import com.aquasuite.ims.service.sales.impl.SalesOrderCompletionService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AutomaticOrderCompletionTest {
    @ParameterizedTest
    @ValueSource(strings = {"eligible", "partial", "wrong-line", "money-short", "no-lines", "pending-change", "cancelled", "draft-invoice", "repeat"})
    void requiresFullDeliveryAndVerifiedMoney(String scenario) {
        var orders = mock(OrderRepository.class);
        var lines = mock(OrderItemRepository.class);
        var invoices = mock(SalesInvoiceService.class);
        var changes = mock(OrderModificationRequestRepository.class);
        var payments = mock(PaymentService.class);
        var progress = mock(DeliveryProgressQuery.class);
        UUID id = UUID.randomUUID(), first = UUID.randomUUID(), second = UUID.randomUUID();
        Order order = new Order();
        order.setOrderId(id);
        order.setOrderStatus(scenario.equals("cancelled") ? "CANCELLED" : "PROCESSING");
        order.setPaymentStatus("PAID");
        order.setTotalAmount(new BigDecimal("100"));
        when(orders.findByIdForUpdate(id)).thenReturn(Optional.of(order));
        SalesInvoice invoice = new SalesInvoice();
        invoice.setStatus(scenario.equals("draft-invoice") ? "DRAFT" : "ISSUED");
        when(invoices.areAllActiveInvoicesIssued(id)).thenReturn(!scenario.equals("draft-invoice"));
        OrderItem a = new OrderItem(), b = new OrderItem();
        a.setOrderItemId(first); a.setQuantity(new BigDecimal("2"));
        b.setOrderItemId(second); b.setQuantity(BigDecimal.ONE);
        when(lines.findByOrderId(id)).thenReturn(scenario.equals("no-lines") ? List.of() : List.of(a,b));
        // Surplus on one line must never cover the missing quantity of another.
        when(progress.deliveredQuantities(id)).thenReturn(switch (scenario) {
            case "partial" -> Map.of(first,BigDecimal.ONE,second,BigDecimal.ONE);
            case "wrong-line" -> Map.of(first,new BigDecimal("3"));
            default -> Map.of(first,new BigDecimal("2"),second,BigDecimal.ONE);
        });
        when(changes.existsByOrderIdAndRequestStatusIn(eq(id),any())).thenReturn(scenario.equals("pending-change"));
        var receivable = new OrderReceivableView(id,new BigDecimal("100"),
                new BigDecimal(scenario.equals("money-short") ? "99" : "100"),
                BigDecimal.ZERO,BigDecimal.ZERO,"PAID",BigDecimal.ZERO,false);
        when(payments.getOrderReceivable(id)).thenReturn(Optional.of(receivable));
        var service = new SalesOrderCompletionService(orders,lines,changes,invoices,payments,progress);
        service.completeIfEligible(id);
        boolean eligible = scenario.equals("eligible") || scenario.equals("repeat");
        assertThat(order.getOrderStatus()).isEqualTo(eligible ? "COMPLETED" : scenario.equals("cancelled") ? "CANCELLED" : "PROCESSING");
        if (scenario.equals("repeat")) service.completeIfEligible(id);
        verify(orders,times(eligible ? 1 : 0)).save(order);
    }
}
