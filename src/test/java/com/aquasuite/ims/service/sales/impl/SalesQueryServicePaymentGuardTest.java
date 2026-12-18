package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.dto.sales.response.SalesOrderPaymentInfoDto;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.enums.sales.OrderModificationRequestStatus;
import com.aquasuite.ims.enums.sales.OrderModificationRequestType;
import com.aquasuite.ims.repository.sales.OrderItemRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestRepository;
import com.aquasuite.ims.repository.sales.OrderPaymentMilestoneRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.QuotationRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceItemRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SalesQueryServicePaymentGuardTest {

    @Mock private OrderRepository orderRepository;
    @Mock private QuotationRepository quotationRepository;
    @Mock private SalesInvoiceRepository salesInvoiceRepository;
    @Mock private SalesInvoiceItemRepository salesInvoiceItemRepository;
    @Mock private OrderPaymentMilestoneRepository orderPaymentMilestoneRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private OrderModificationRequestRepository orderModificationRequestRepository;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private ApplicationEventPublisher eventPublisher;

    @InjectMocks private SalesQueryServiceImpl salesQueryService;

    @Test
    void getOrderPaymentInfoBlocksPaymentsDuringPendingCancelOrPendingFullCancellationReview() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .orderId(orderId)
                .orderCode("SO-TEST-01")
                .customerId(UUID.randomUUID())
                .orderStatus("PROCESSING")
                .paymentStatus("UNPAID")
                .totalAmount(new BigDecimal("1000000"))
                .build();

        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(salesInvoiceRepository.findByOrderIdAndInvoiceType(orderId, "STORE")).thenReturn(Optional.empty());

        when(orderModificationRequestRepository.existsByOrderIdAndRequestStatusIn(
                orderId, List.of(OrderModificationRequestStatus.PENDING_CANCEL)))
                .thenReturn(true);
        Optional<SalesOrderPaymentInfoDto> pendingCancelInfo = salesQueryService.getOrderPaymentInfo(orderId);
        assertThat(pendingCancelInfo).isPresent();
        assertThat(pendingCancelInfo.get().validForPayment()).isFalse();

        when(orderModificationRequestRepository.existsByOrderIdAndRequestStatusIn(
                orderId, List.of(OrderModificationRequestStatus.PENDING_CANCEL)))
                .thenReturn(false);
        when(orderModificationRequestRepository.existsByOrderIdAndRequestStatusInAndRequestTypeIn(
                orderId,
                List.of(OrderModificationRequestStatus.PENDING_REVIEW),
                List.of(OrderModificationRequestType.FULL_CANCELLATION)))
                .thenReturn(true);
        Optional<SalesOrderPaymentInfoDto> pendingFullCancelReviewInfo = salesQueryService.getOrderPaymentInfo(orderId);
        assertThat(pendingFullCancelReviewInfo).isPresent();
        assertThat(pendingFullCancelReviewInfo.get().validForPayment()).isFalse();

        when(orderModificationRequestRepository.existsByOrderIdAndRequestStatusInAndRequestTypeIn(
                orderId,
                List.of(OrderModificationRequestStatus.PENDING_REVIEW),
                List.of(OrderModificationRequestType.FULL_CANCELLATION)))
                .thenReturn(false);
        Optional<SalesOrderPaymentInfoDto> clearInfo = salesQueryService.getOrderPaymentInfo(orderId);
        assertThat(clearInfo).isPresent();
        assertThat(clearInfo.get().validForPayment()).isTrue();
    }
}
