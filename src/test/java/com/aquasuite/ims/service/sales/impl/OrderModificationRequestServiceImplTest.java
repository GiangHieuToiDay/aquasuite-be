package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.service.finance.CreditControlService;
import com.aquasuite.ims.service.finance.PaymentService;
import com.aquasuite.ims.service.finance.PaymentAllocationService;
import com.aquasuite.ims.dto.finance.command.OrderModificationSettlementCommand;
import com.aquasuite.ims.dto.finance.response.CreditAuthorizationDecision;
import com.aquasuite.ims.dto.finance.response.VerifiedPaymentSummary;
import com.aquasuite.ims.service.fulfillment.DeliveryCodQueryService;
import com.aquasuite.ims.dto.fulfillment.response.OrderDeliverySnapshot;
import com.aquasuite.ims.service.inventory.StockReservationService;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;
import com.aquasuite.ims.entity.sales.OrderModificationRequest;
import com.aquasuite.ims.entity.sales.OrderModificationRequestItem;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.sales.OrderModificationItemAction;
import com.aquasuite.ims.enums.sales.OrderModificationRequestStatus;
import com.aquasuite.ims.enums.sales.OrderModificationRequestType;
import com.aquasuite.ims.mapper.sales.OrderModificationRequestMapper;
import com.aquasuite.ims.dto.sales.request.ApproveOrderModificationRequest;
import com.aquasuite.ims.dto.sales.request.CreateOrderModificationRequest;
import com.aquasuite.ims.dto.sales.request.RecordOrderModificationTaxResultRequest;
import com.aquasuite.ims.dto.sales.request.ReviewOrderModificationRequest;
import com.aquasuite.ims.dto.sales.response.OrderModificationRequestResponse;
import com.aquasuite.ims.dto.sales.response.CustomerOrderModificationRequestResponse;
import com.aquasuite.ims.repository.sales.OrderItemRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestItemRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceItemRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.sales.OrderModificationErrorCode;
import com.aquasuite.ims.exception.sales.SalesErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderModificationRequestServiceImplTest {
    @Mock private OrderModificationRequestRepository requestRepository;
    @Mock private OrderModificationRequestItemRepository itemRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private SalesInvoiceRepository invoiceRepository;
    @Mock private SalesInvoiceItemRepository invoiceItemRepository;
    @Mock private OrderModificationRequestMapper mapper;
    @Mock private DeliveryCodQueryService deliveries;
    @Mock private PaymentService payments;
    @Mock private PaymentAllocationService paymentAllocations;
    @Mock private CatalogLookupService catalogApi;
    @Mock private StockReservationService reservations;
    @Mock private ApplicationEventPublisher events;
    @InjectMocks private OrderModificationRequestServiceImpl service;

    @Test
    void listActiveForCustomerReturnsOnlyRequestsInActiveStatuses() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        OrderModificationRequest activeRequest = OrderModificationRequest.builder()
                .modificationRequestId(requestId)
                .orderId(orderId)
                .customerId(customerId)
                .requestType(OrderModificationRequestType.ADDRESS_CHANGE)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .customerReason("Update delivery address")
                .createdAt(java.time.OffsetDateTime.parse("2026-11-29T00:00:00Z"))
                .build();
        when(requestRepository.findByCustomerIdAndRequestStatusInOrderByCreatedAtDesc(
                eq(customerId), eq(List.of(
                        OrderModificationRequestStatus.PENDING_REVIEW,
                        OrderModificationRequestStatus.PENDING_CANCEL))))
                .thenReturn(List.of(activeRequest));

        List<CustomerOrderModificationRequestResponse> result = service.listActiveForCustomer(customerId);

        assertEquals(1, result.size());
        assertEquals(requestId, result.getFirst().id());
        assertEquals(orderId, result.getFirst().orderId());
        assertEquals(OrderModificationRequestStatus.PENDING_REVIEW, result.getFirst().requestStatus());
    }

    @Test
    void customerRequestRequiresOrderOwnershipAndPersistsAuthenticatedCustomer() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING").build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(requestRepository.save(any(OrderModificationRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(mapper.toResponse(any(OrderModificationRequest.class)))
                .thenAnswer(invocation -> {
                    OrderModificationRequest saved = invocation.getArgument(0);
                    return OrderModificationRequestResponse.builder()
                            .id(saved.getModificationRequestId())
                            .orderId(saved.getOrderId())
                            .customerId(saved.getCustomerId())
                            .requestType(saved.getRequestType())
                            .requestStatus(saved.getRequestStatus())
                            .customerReason(saved.getCustomerReason())
                            .createdAt(saved.getCreatedAt())
                            .build();
                });

        var response = service.createForCustomer(CreateOrderModificationRequest.builder()
                        .orderId(orderId)
                        .requestType("ADDRESS_CHANGE")
                        .customerReason("Update delivery location")
                        .requestedDeliveryAddress("New delivery address")
                        .build(),
                userId, customerId);

        assertEquals(orderId, response.getOrderId());
        assertEquals(customerId, response.getCustomerId());
        assertEquals(OrderModificationRequestType.ADDRESS_CHANGE, response.getRequestType());
        assertEquals(OrderModificationRequestStatus.PENDING_REVIEW, response.getRequestStatus());
        verify(requestRepository).save(any(OrderModificationRequest.class));
    }

    @Test
    void customerCannotSubmitModificationRequestForAnotherCustomersOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(UUID.randomUUID())
                .orderStatus("PROCESSING").build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        AppException exception = assertThrows(AppException.class, () -> service.createForCustomer(
                CreateOrderModificationRequest.builder()
                        .orderId(orderId)
                        .requestType("FULL_CANCELLATION")
                        .customerReason("Cancel this order")
                        .build(),
                UUID.randomUUID(), UUID.randomUUID()));

        assertEquals(CommonErrorCode.ACCESS_DENIED, exception.getErrorCode());
        verify(requestRepository, never()).save(any(OrderModificationRequest.class));
        verify(deliveries, never()).lockByOrderId(any());
    }

    // =============================== REJECT ===============================

    @Test
    void rejectLocksProcessingOrderAndRecordsReviewerDecision() {
        UUID requestId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        OrderModificationRequestResponse response = new OrderModificationRequestResponse();
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(mapper.toResponse(request)).thenReturn(response);
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.reject(requestId, ReviewOrderModificationRequest.builder().decisionNote("No stock change allowed").build(), actorId);

        assertEquals(OrderModificationRequestStatus.REJECTED, request.getRequestStatus());
        assertEquals(actorId, request.getReviewedBy());
        assertEquals("No stock change allowed", request.getDecisionNote());
        verify(requestRepository).findByIdForUpdate(requestId);
        verify(orderRepository).findByIdForUpdate(orderId);
    }

    @Test
    void rejectRefusesAlreadyReviewedRequest() {
        UUID requestId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId)
                .requestStatus(OrderModificationRequestStatus.APPROVED).build();
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));

        assertThrows(AppException.class, () -> service.reject(requestId,
                ReviewOrderModificationRequest.builder().decisionNote("late").build(), UUID.randomUUID()));
    }

    // =============================== APPROVE ===============================

    @Test
    void unpaidDraftReductionUpdatesOrderLineInvoiceAndApprovesAtomically() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(customerId)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("100.00")).build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(variantId)
                .quantity(new BigDecimal("2.00")).unitPrice(new BigDecimal("50.00"))
                .discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("100.00")).build();
        SalesInvoice invoice = SalesInvoice.builder().invoiceId(invoiceId).status("DRAFT")
                .discountAmount(BigDecimal.ZERO).totalAmount(new BigDecimal("100.00")).build();
        SalesInvoiceItem invoiceItem = SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId)
                .orderItemId(orderItemId).variantId(variantId).quantity(new BigDecimal("2.00"))
                .unitPrice(new BigDecimal("50.00")).discountAmount(BigDecimal.ZERO).taxRate(BigDecimal.ZERO)
                .lineTotal(new BigDecimal("100.00")).build();
        OrderModificationRequestItem requested = OrderModificationRequestItem.builder()
                .modificationRequestId(requestId).orderItemId(orderItemId).originalVariantId(variantId)
                .changeAction(OrderModificationItemAction.REDUCE).originalQuantity(new BigDecimal("2.00"))
                .requestedQuantity(BigDecimal.ONE)
                .unitPriceSnapshot(new BigDecimal("50.00")).build();
        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Reduce unavailable line");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(requested));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem));
        when(invoiceItemRepository.findByInvoiceIdInForUpdate(List.of(invoiceId))).thenReturn(List.of(invoiceItem));
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.approve(requestId, approve, actorId, true);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals(0, BigDecimal.ONE.compareTo(orderItem.getQuantity()));
        assertEquals(new BigDecimal("50.00"), order.getTotalAmount());
        assertEquals(0, BigDecimal.ONE.compareTo(invoiceItem.getQuantity()));
        verify(events).publishEvent((Object) any());
    }

    @Test
    void unpaidDraftReductionProratesInvoiceDiscountAndRetainsOriginalTaxRate() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), itemId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID(), invoiceId = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId)
                .customerId(UUID.randomUUID()).requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING").totalAmount(new BigDecimal("198.00")).build();
        var line = OrderItem.builder().orderItemId(itemId).orderId(orderId).variantId(variantId)
                .quantity(new BigDecimal("2")).unitPrice(new BigDecimal("100")).discountAmount(BigDecimal.ZERO)
                .lineTotal(new BigDecimal("200")).build();
        var invoice = SalesInvoice.builder().invoiceId(invoiceId).status("DRAFT").subtotal(new BigDecimal("200"))
                .discountAmount(new BigDecimal("20")).taxAmount(new BigDecimal("18")).totalAmount(new BigDecimal("198")).build();
        var invoiceItem = SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId).orderItemId(itemId)
                .variantId(variantId).quantity(new BigDecimal("2")).unitPrice(new BigDecimal("100"))
                .discountAmount(BigDecimal.ZERO).taxRate(new BigDecimal("10")).lineTotal(new BigDecimal("200")).build();
        var change = OrderModificationRequestItem.builder().modificationRequestId(requestId).orderItemId(itemId)
                .originalVariantId(variantId).changeAction(OrderModificationItemAction.REDUCE)
                .originalQuantity(new BigDecimal("2")).requestedQuantity(BigDecimal.ONE).unitPriceSnapshot(new BigDecimal("100")).build();
        var decision = new ApproveOrderModificationRequest(); decision.setDecisionNote("Reduce");
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(change));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(line));
        when(invoiceItemRepository.findByInvoiceIdInForUpdate(List.of(invoiceId))).thenReturn(List.of(invoiceItem));
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        service.approve(requestId, decision, UUID.randomUUID(), true);
        assertEquals(0, invoice.getDiscountAmount().compareTo(new BigDecimal("10")));
        assertEquals(0, invoice.getTaxAmount().compareTo(new BigDecimal("9")));
        assertEquals(0, order.getTotalAmount().compareTo(new BigDecimal("99")));
    }

    @Test
    void refundOnlyCancellationWaitsForVerifiedRefundAndNeedsNoTaxInvoice() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), refundId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder().modificationRequestId(requestId)
                .orderId(orderId).customerId(UUID.randomUUID()).requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).refundTransactionId(refundId).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        SalesInvoice invoice = SalesInvoice.builder().invoiceId(UUID.randomUUID()).orderId(orderId).status("DRAFT").build();
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(payments.findCustomerRefund(refundId)).thenReturn(
                Optional.of(new com.aquasuite.ims.dto.finance.response.RefundSettlementView(refundId, orderId, BigDecimal.TEN, "PENDING")),
                Optional.of(new com.aquasuite.ims.dto.finance.response.RefundSettlementView(refundId, orderId, BigDecimal.TEN, "VERIFIED")));
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        assertThrows(AppException.class, () -> service.completeRefundOnlyCancellation(requestId, UUID.randomUUID()));
        assertEquals("PROCESSING", order.getOrderStatus());
        service.completeRefundOnlyCancellation(requestId, UUID.randomUUID());
        assertEquals("CANCELLED", order.getOrderStatus());
        assertEquals("CANCELLED", invoice.getStatus());
        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
    }

    @Test
    void refundOnlyCancellationRejectsRefundFromAnotherOrder() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), refundId = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId)
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).refundTransactionId(refundId).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        when(payments.findCustomerRefund(refundId)).thenReturn(Optional.of(
                new com.aquasuite.ims.dto.finance.response.RefundSettlementView(refundId, UUID.randomUUID(), BigDecimal.TEN, "VERIFIED")));
        assertThrows(AppException.class, () -> service.completeRefundOnlyCancellation(requestId, UUID.randomUUID()));
        assertEquals("PROCESSING", order.getOrderStatus());
    }

    @Test
    void paidCancellationWaitsForRefundVerificationInsteadOfCancellingOrder() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID refundId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("100.00")).build();
        SalesInvoice invoice = SalesInvoice.builder().invoiceId(UUID.randomUUID()).status("DRAFT").build();
        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Customer requested cancellation");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(invoiceRepository.findElectronicallyIntegratedInvoicesByOrderId(orderId)).thenReturn(List.of());
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("100.00")));
        when(payments.createPendingCustomerRefund(any())).thenReturn(refundId);
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.approve(requestId, approve, UUID.randomUUID(), true);

        assertEquals(OrderModificationRequestStatus.PENDING_CANCEL, request.getRequestStatus());
        assertEquals(refundId, request.getRefundTransactionId());
        assertEquals("PROCESSING", order.getOrderStatus());
        verify(payments).createPendingCustomerRefund(any());
    }

    @Test
    void paidReductionCalculatesRefundIncludingTaxAndProportionalInvoiceDiscount() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), itemId = UUID.randomUUID(), variantId = UUID.randomUUID(), invoiceId = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW).requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING").totalAmount(new BigDecimal("198.00")).build();
        var line = OrderItem.builder().orderItemId(itemId).orderId(orderId).variantId(variantId).quantity(new BigDecimal("2"))
                .unitPrice(new BigDecimal("100")).discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("200")).build();
        var invoice = SalesInvoice.builder().invoiceId(invoiceId).status("DRAFT").subtotal(new BigDecimal("200"))
                .discountAmount(new BigDecimal("20")).taxAmount(new BigDecimal("18")).totalAmount(new BigDecimal("198")).build();
        var invoiceLine = SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId).orderItemId(itemId)
                .variantId(variantId).quantity(new BigDecimal("2")).unitPrice(new BigDecimal("100"))
                .discountAmount(BigDecimal.ZERO).taxRate(new BigDecimal("10")).lineTotal(new BigDecimal("200")).build();
        var change = OrderModificationRequestItem.builder().orderItemId(itemId).originalVariantId(variantId).originalQuantity(new BigDecimal("2"))
                .requestedQuantity(BigDecimal.ONE).unitPriceSnapshot(new BigDecimal("100")).changeAction(OrderModificationItemAction.REDUCE).build();
        var decision = new ApproveOrderModificationRequest(); decision.setDecisionNote("Reduce");
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(invoiceRepository.findElectronicallyIntegratedInvoicesByOrderId(orderId)).thenReturn(List.of());
        when(invoiceItemRepository.findByInvoiceIdInForUpdate(List.of(invoiceId))).thenReturn(List.of(invoiceLine));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("198")));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(change));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(line));
        when(payments.createPendingCustomerRefund(any())).thenReturn(UUID.randomUUID());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        service.approve(requestId, decision, UUID.randomUUID(), true);
        var capture = org.mockito.ArgumentCaptor.forClass(com.aquasuite.ims.dto.finance.command.PendingCustomerRefundCommand.class);
        verify(payments).createPendingCustomerRefund(capture.capture());
        assertEquals(0, capture.getValue().amount().compareTo(new BigDecimal("99")));
        assertEquals(0, request.getApprovedOrderTotal().compareTo(new BigDecimal("99")));
        assertEquals(0, invoiceLine.getQuantity().compareTo(new BigDecimal("2")));
    }

    @Test
    void paidSwapUsesPriceApprovedByOwnerWhenCompletingDraftInvoice() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), itemId = UUID.randomUUID();
        UUID oldVariant = UUID.randomUUID(), newVariant = UUID.randomUUID(), invoiceId = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW).requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING").totalAmount(new BigDecimal("110"))
                .subtotal(new BigDecimal("100")).paymentStatus("PAID").build();
        var line = OrderItem.builder().orderItemId(itemId).orderId(orderId).variantId(oldVariant).quantity(BigDecimal.ONE)
                .unitPrice(new BigDecimal("100")).discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("100")).build();
        var invoice = SalesInvoice.builder().invoiceId(invoiceId).status("DRAFT").subtotal(new BigDecimal("100"))
                .discountAmount(BigDecimal.ZERO).taxAmount(new BigDecimal("10")).totalAmount(new BigDecimal("110")).build();
        var invoiceLine = SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId).orderItemId(itemId)
                .variantId(oldVariant).quantity(BigDecimal.ONE).unitPrice(new BigDecimal("100"))
                .discountAmount(BigDecimal.ZERO).taxRate(new BigDecimal("10")).lineTotal(new BigDecimal("100")).build();
        var change = OrderModificationRequestItem.builder().orderItemId(itemId).originalVariantId(oldVariant).originalQuantity(BigDecimal.ONE)
                .requestedVariantId(newVariant).unitPriceSnapshot(new BigDecimal("100")).changeAction(OrderModificationItemAction.SWAP).build();
        var sku = CatalogSkuSummaryDto.builder().variantId(newVariant).sku("NEW").productName("New")
                .sellingPrice(new BigDecimal("200")).status("ACTIVE").build();
        var items = new java.util.ArrayList<OrderItem>(); items.add(line);
        var decision = new ApproveOrderModificationRequest(); decision.setDecisionNote("Swap");
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(invoiceRepository.findElectronicallyIntegratedInvoicesByOrderId(orderId)).thenReturn(List.of());
        when(invoiceItemRepository.findByInvoiceIdInForUpdate(List.of(invoiceId))).thenReturn(List.of(invoiceLine));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("110")));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(change));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenAnswer(inv -> List.copyOf(items));
        when(orderItemRepository.save(any(OrderItem.class))).thenAnswer(inv -> { OrderItem saved = inv.getArgument(0); items.add(saved); return saved; });
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(catalogApi.getSkuSummary(newVariant)).thenReturn(Optional.of(sku));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        service.approve(requestId, decision, UUID.randomUUID(), true);
        assertEquals(0, request.getApprovedOrderTotal().compareTo(new BigDecimal("220")));
        service.completeRefundOnlyCancellation(requestId, UUID.randomUUID());
        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals(0, order.getTotalAmount().compareTo(new BigDecimal("220")));
        assertEquals("PARTIALLY_PAID", order.getPaymentStatus());
        assertEquals(newVariant, items.get(1).getVariantId());
        assertEquals(0, items.get(1).getUnitPrice().compareTo(new BigDecimal("200")));
        verify(catalogApi).getSkuSummary(newVariant);
    }

    @Test
    void paidReductionCalculatesRefundUsingDiscountedLineTotal() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), itemId = UUID.randomUUID(), variantId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder().modificationRequestId(requestId)
                .orderId(orderId).customerId(UUID.randomUUID()).requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING").totalAmount(new BigDecimal("180.00")).build();
        OrderItem line = OrderItem.builder().orderItemId(itemId).orderId(orderId).variantId(variantId)
                .quantity(new BigDecimal("2")).unitPrice(new BigDecimal("100"))
                .discountAmount(new BigDecimal("20")).lineTotal(new BigDecimal("180")).build();
        OrderModificationRequestItem change = OrderModificationRequestItem.builder().orderItemId(itemId)
                .originalVariantId(variantId).originalQuantity(new BigDecimal("2"))
                .requestedQuantity(BigDecimal.ONE).changeAction(OrderModificationItemAction.REDUCE).build();
        ApproveOrderModificationRequest decision = new ApproveOrderModificationRequest(); decision.setDecisionNote("Reduce");
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        when(invoiceRepository.findElectronicallyIntegratedInvoicesByOrderId(orderId)).thenReturn(List.of());
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("180")));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(change));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(line));
        when(payments.createPendingCustomerRefund(any())).thenReturn(UUID.randomUUID());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        service.approve(requestId, decision, UUID.randomUUID(), true);
        var capture = org.mockito.ArgumentCaptor.forClass(com.aquasuite.ims.dto.finance.command.PendingCustomerRefundCommand.class);
        verify(payments).createPendingCustomerRefund(capture.capture());
        assertEquals(0, capture.getValue().amount().compareTo(new BigDecimal("90")));
    }

    // =============================== ADDRESS_CHANGE on paid order ===============================

    @Test
    void addressChangeOnPaidOrderApprovesImmediatelyAndUpdatesAddress() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ADDRESS_CHANGE)
                .requestedDeliveryAddress("123 New Street").build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("500.00")).deliveryAddress("Old Address").build();
        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Address updated");
        approve.setRequestedDeliveryAddress("123 New Street");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        // Order has verified payments — previously would route to PENDING_CANCEL
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("200.00")));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.approve(requestId, approve, actorId, false);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals(BigDecimal.ZERO, request.getPriceDifference());
        assertEquals("123 New Street", order.getDeliveryAddress());
        // Should not have created a refund
        verify(payments, never()).createPendingCustomerRefund(any());
    }

    // =============================== SWAP ===============================

    @Test
    void swapItemReplacesLineAndReallocatesReservation() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID oldVariantId = UUID.randomUUID();
        UUID newVariantId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID reservationId = UUID.randomUUID();

        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(customerId)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("100.00")).build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(oldVariantId)
                .quantity(new BigDecimal("1.00")).unitPrice(new BigDecimal("100.00"))
                .discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("100.00")).productName("Old Product").build();
        OrderItem replacementLine = OrderItem.builder().orderItemId(UUID.randomUUID()).orderId(orderId)
                .variantId(newVariantId).quantity(new BigDecimal("1.00")).unitPrice(new BigDecimal("120.00"))
                .discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("120.00")).build();
        SalesInvoice invoice = SalesInvoice.builder().invoiceId(invoiceId).status("DRAFT")
                .discountAmount(BigDecimal.ZERO).totalAmount(new BigDecimal("100.00")).build();
        SalesInvoiceItem invoiceItem = SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId)
                .orderItemId(orderItemId).variantId(oldVariantId).quantity(new BigDecimal("1.00"))
                .unitPrice(new BigDecimal("100.00")).discountAmount(BigDecimal.ZERO).taxRate(BigDecimal.ZERO)
                .lineTotal(new BigDecimal("100.00")).build();
        OrderModificationRequestItem requested = OrderModificationRequestItem.builder()
                .modificationRequestId(requestId).orderItemId(orderItemId).originalVariantId(oldVariantId)
                .requestedVariantId(newVariantId).changeAction(OrderModificationItemAction.SWAP)
                .originalQuantity(new BigDecimal("1.00")).unitPriceSnapshot(new BigDecimal("100.00")).build();

        CatalogSkuSummaryDto newSku = CatalogSkuSummaryDto.builder().variantId(newVariantId)
                .sku("NEW-SKU").productName("New Product").variantName("New Variant")
                .sellingPrice(new BigDecimal("120.00")).status("ACTIVE").build();

        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Swap to upgraded model");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(requested));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem, replacementLine));
        when(invoiceItemRepository.findByInvoiceIdInForUpdate(List.of(invoiceId))).thenReturn(List.of(invoiceItem));
        when(catalogApi.getSkuSummary(newVariantId)).thenReturn(Optional.of(newSku));
        when(reservations.findByOrder(orderId)).thenReturn(List.of(
                new StockReservationService.Reservation(reservationId, orderId, orderItemId, oldVariantId,
                        "WH-01", new BigDecimal("0.60"), new BigDecimal("0.60"),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                new StockReservationService.Reservation(UUID.randomUUID(), orderId, orderItemId, oldVariantId,
                        "WH-02", new BigDecimal("0.40"), new BigDecimal("0.40"),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)));
        when(orderItemRepository.save(any(OrderItem.class))).thenReturn(replacementLine);
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.approve(requestId, approve, actorId, true);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals(BigDecimal.ZERO, orderItem.getQuantity());
        verify(reservations, org.mockito.Mockito.times(2)).release(any(StockReservationService.Release.class));
        var reserved = org.mockito.ArgumentCaptor.forClass(StockReservationService.Reserve.class);
        verify(reservations, org.mockito.Mockito.times(2)).reserve(reserved.capture());
        assertEquals(0, reserved.getAllValues().stream().map(StockReservationService.Reserve::requestedQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(BigDecimal.ONE));
    }

    // =============================== FULL_CANCELLATION unpaid ===============================

    @Test
    void fullCancellationUnpaidCancelsOrderAndInvoicesImmediately() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("100.00")).build();
        SalesInvoice invoice = SalesInvoice.builder().invoiceId(invoiceId).orderId(orderId).status("DRAFT").build();
        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Cancel order");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.approve(requestId, approve, actorId, true);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals("CANCELLED", order.getOrderStatus());
        assertEquals("CANCELLED", invoice.getStatus());
    }

    // =============================== recordTaxResult ===============================

    @Test
    void recordTaxResultCancelsOriginalOrderWhenReplacementOrderExists() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID replacementOrderId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .replacementOrderId(replacementOrderId).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        SalesInvoice resultInvoice = SalesInvoice.builder().invoiceId(invoiceId)
                .orderId(replacementOrderId).customerId(request.getCustomerId()).status("ISSUED").build();
        SalesInvoice draftInvoice = SalesInvoice.builder().invoiceId(UUID.randomUUID())
                .orderId(orderId).status("DRAFT").build();
        RecordOrderModificationTaxResultRequest body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("TAX-REF-001");
        body.setResultingInvoiceId(invoiceId);
        body.setReplacementOrderId(replacementOrderId);

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(resultInvoice));
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(draftInvoice));
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.recordTaxResult(requestId, body, actorId);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals("CANCELLED", order.getOrderStatus());
    }

    @Test
    void replacementInvoiceTotalsMustMatchApprovedOrderValue() {
        UUID requestId=UUID.randomUUID(), orderId=UUID.randomUUID(), targetId=UUID.randomUUID(), customer=UUID.randomUUID(), invoiceId=UUID.randomUUID();
        var request=OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId).customerId(customer)
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL).requestType(OrderModificationRequestType.ITEM_CHANGE)
                .approvedOrderTotal(new BigDecimal("220")).build();
        var order=Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        var replacement=Order.builder().orderId(targetId).customerId(customer).orderStatus("PROCESSING").totalAmount(new BigDecimal("220")).build();
        var invoice=SalesInvoice.builder().invoiceId(invoiceId).orderId(targetId).customerId(customer).status("ISSUED")
                .invoiceType("STORE").totalAmount(new BigDecimal("200")).build();
        var body=new RecordOrderModificationTaxResultRequest(); body.setTaxResultReference("REF"); body.setResultingInvoiceId(invoiceId); body.setReplacementOrderId(targetId);
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdForUpdate(targetId)).thenReturn(Optional.of(replacement));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.findByOrderIdForUpdate(targetId)).thenReturn(List.of(invoice));
        assertThrows(AppException.class, () -> service.recordTaxResult(requestId, body, UUID.randomUUID()));
        assertEquals("PROCESSING", order.getOrderStatus());
        invoice.setTotalAmount(new BigDecimal("220"));
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        service.recordTaxResult(requestId, body, UUID.randomUUID());
        assertEquals("CANCELLED", order.getOrderStatus());
        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
    }

    @Test
    void replacementOrderWithDifferentTotalIsRejected() {
        UUID requestId=UUID.randomUUID(), orderId=UUID.randomUUID(), otherOrder=UUID.randomUUID(), customer=UUID.randomUUID(), invoiceId=UUID.randomUUID();
        var request=OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId).customerId(customer)
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL).requestType(OrderModificationRequestType.ITEM_CHANGE)
                .approvedOrderTotal(new BigDecimal("200")).build();
        var order=Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        var replacement=Order.builder().orderId(otherOrder).customerId(customer).orderStatus("PROCESSING").totalAmount(new BigDecimal("250")).build();
        var invoice=SalesInvoice.builder().invoiceId(invoiceId).orderId(otherOrder).customerId(customer).status("ISSUED").build();
        var body=new RecordOrderModificationTaxResultRequest(); body.setTaxResultReference("REF"); body.setResultingInvoiceId(invoiceId); body.setReplacementOrderId(otherOrder);
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdForUpdate(otherOrder)).thenReturn(Optional.of(replacement));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        assertThrows(AppException.class, () -> service.recordTaxResult(requestId, body, UUID.randomUUID()));
        assertEquals("PROCESSING", order.getOrderStatus());
    }

    @Test
    void replacementInvoiceFromAnotherCustomerIsRejected() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), replacementOrderId = UUID.randomUUID(), invoiceId = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId)
                .customerId(UUID.randomUUID()).requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        var invoice = SalesInvoice.builder().invoiceId(invoiceId).orderId(replacementOrderId)
                .customerId(UUID.randomUUID()).status("ISSUED").build();
        var body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("REF"); body.setReplacementOrderId(replacementOrderId); body.setResultingInvoiceId(invoiceId);
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        assertThrows(AppException.class, () -> service.recordTaxResult(requestId, body, UUID.randomUUID()));
        assertEquals(OrderModificationRequestStatus.PENDING_CANCEL, request.getRequestStatus());
        assertEquals("PROCESSING", order.getOrderStatus());
    }

    @Test
    void recordTaxResultFullCancellationCancelsOrder() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        SalesInvoice resultInvoice = SalesInvoice.builder().invoiceId(invoiceId)
                .orderId(orderId).status("ISSUED").build();
        SalesInvoice draftInvoice = SalesInvoice.builder().invoiceId(UUID.randomUUID())
                .orderId(orderId).status("DRAFT").build();
        RecordOrderModificationTaxResultRequest body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("TAX-REF-002");
        body.setResultingInvoiceId(invoiceId);

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(resultInvoice));
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(draftInvoice));
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.recordTaxResult(requestId, body, actorId);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals("CANCELLED", order.getOrderStatus());
    }

    @Test
    void taxLinkedRequestRejectsUnrelatedOrCancelledResultInvoice() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), originalId = UUID.randomUUID(), resultId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId)
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL).requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(originalId).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        SalesInvoice invoice = SalesInvoice.builder().invoiceId(resultId).orderId(orderId).invoiceType("STORE").status("ISSUED").build();
        RecordOrderModificationTaxResultRequest body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("REF"); body.setResultingInvoiceId(resultId);
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(resultId)).thenReturn(Optional.of(invoice));
        assertThrows(AppException.class, () -> service.recordTaxResult(requestId, body, UUID.randomUUID()));
        invoice.setInvoiceType("ADJUSTMENT"); invoice.setOriginalInvoiceId(originalId); invoice.setStatus("CANCELLED");
        assertThrows(AppException.class, () -> service.recordTaxResult(requestId, body, UUID.randomUUID()));
        assertEquals(OrderModificationRequestStatus.PENDING_CANCEL, request.getRequestStatus());
    }

    @Test
    void recordTaxResultItemChangeWithNegativeAdjustmentReducesSameOrderTotal() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID origInvoiceId = UUID.randomUUID();
        UUID adjInvoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(origInvoiceId).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .paymentMethod("CREDIT").totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice adjInvoice = SalesInvoice.builder().invoiceId(adjInvoiceId)
                .orderId(orderId).originalInvoiceId(origInvoiceId)
                .invoiceType("ADJUSTMENT").status("ISSUED")
                .totalAmount(new BigDecimal("-60.00")).build();
        RecordOrderModificationTaxResultRequest body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("ADJ-001");
        body.setResultingInvoiceId(adjInvoiceId);

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(adjInvoiceId)).thenReturn(Optional.of(adjInvoice));
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.recordTaxResult(requestId, body, actorId);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals("PROCESSING", order.getOrderStatus());
        assertEquals(new BigDecimal("140.00"), order.getTotalAmount());
        assertEquals(new BigDecimal("140.00"), request.getPriceDifference());
    }

    @Test
    void taxAdjustmentDoesNotSubtractTaxFromOrderSubtotal() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), originalId = UUID.randomUUID(), resultId = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId)
                .customerId(UUID.randomUUID()).requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).originalInvoiceId(originalId).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .subtotal(new BigDecimal("200.00")).totalAmount(new BigDecimal("220.00")).build();
        var adjustment = SalesInvoice.builder().invoiceId(resultId).orderId(orderId).originalInvoiceId(originalId)
                .invoiceType("ADJUSTMENT").status("ISSUED").subtotal(new BigDecimal("-50.00"))
                .taxAmount(new BigDecimal("-5.00")).totalAmount(new BigDecimal("-55.00")).build();
        var body = new RecordOrderModificationTaxResultRequest(); body.setTaxResultReference("TAX"); body.setResultingInvoiceId(resultId);
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(resultId)).thenReturn(Optional.of(adjustment));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        service.recordTaxResult(requestId, body, UUID.randomUUID());
        assertEquals(0, order.getSubtotal().compareTo(new BigDecimal("150.00")));
        assertEquals(0, order.getTotalAmount().compareTo(new BigDecimal("165.00")));
    }

    @Test
    void historicalPendingItemRequestWithoutApprovedSnapshotIsNotGuessed() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId)
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL).requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING").build();
        var body = new RecordOrderModificationTaxResultRequest(); body.setTaxResultReference("REF"); body.setResultingInvoiceId(UUID.randomUUID());
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId))
                .thenReturn(List.of(OrderModificationRequestItem.builder().build()));
        var ex = assertThrows(AppException.class, () -> service.recordTaxResult(requestId, body, UUID.randomUUID()));
        assertEquals(OrderModificationErrorCode.APPROVED_SNAPSHOT_MISSING, ex.getErrorCode());
        verify(paymentAllocations, never()).reconcileOrderModification(any());
        assertEquals(OrderModificationRequestStatus.PENDING_CANCEL, request.getRequestStatus());
    }

    @Test
    void sameOrderReplacementUsesApprovedSkuAndChecksInvoiceTotal() {
        UUID requestId = UUID.randomUUID(), orderId = UUID.randomUUID(), originalId = UUID.randomUUID(), resultId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID(), oldVariant = UUID.randomUUID(), newVariant = UUID.randomUUID();
        var request = OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL).requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(originalId).approvedOrderTotal(new BigDecimal("220")).build();
        var order = Order.builder().orderId(orderId).orderStatus("PROCESSING").totalAmount(new BigDecimal("110"))
                .subtotal(new BigDecimal("100")).paymentStatus("PAID").build();
        var oldLine = OrderItem.builder().orderItemId(itemId).orderId(orderId).variantId(oldVariant).quantity(BigDecimal.ONE)
                .unitPrice(new BigDecimal("100")).discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("100")).build();
        var change = OrderModificationRequestItem.builder().orderItemId(itemId).originalVariantId(oldVariant)
                .originalQuantity(BigDecimal.ONE).requestedVariantId(newVariant).unitPriceSnapshot(new BigDecimal("100"))
                .changeAction(OrderModificationItemAction.SWAP).approvedUnitPrice(new BigDecimal("200"))
                .approvedSku("NEW").approvedProductName("New product").build();
        var original = SalesInvoice.builder().invoiceId(originalId).orderId(orderId).status("ISSUED")
                .subtotal(new BigDecimal("100")).totalAmount(new BigDecimal("110")).build();
        var result = SalesInvoice.builder().invoiceId(resultId).orderId(orderId).originalInvoiceId(originalId)
                .invoiceType("REPLACEMENT").status("ISSUED").subtotal(new BigDecimal("200"))
                .taxAmount(new BigDecimal("20")).totalAmount(new BigDecimal("210")).build();
        var body = new RecordOrderModificationTaxResultRequest(); body.setTaxResultReference("REF"); body.setResultingInvoiceId(resultId);
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(resultId)).thenReturn(Optional.of(result));
        when(invoiceRepository.findByInvoiceIdForUpdate(originalId)).thenReturn(Optional.of(original));
        assertThrows(AppException.class, () -> service.recordTaxResult(requestId, body, UUID.randomUUID()));
        assertEquals(0, oldLine.getQuantity().compareTo(BigDecimal.ONE));
        result.setTotalAmount(new BigDecimal("220"));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(change));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(oldLine));
        when(orderItemRepository.save(any(OrderItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(reservations.findByOrder(orderId)).thenReturn(List.of());
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("110")));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        service.recordTaxResult(requestId, body, UUID.randomUUID());
        var saved = org.mockito.ArgumentCaptor.forClass(OrderItem.class);
        verify(orderItemRepository).save(saved.capture());
        assertEquals(newVariant, saved.getValue().getVariantId());
        assertEquals(0, saved.getValue().getUnitPrice().compareTo(new BigDecimal("200")));
        assertEquals("PARTIALLY_PAID", order.getPaymentStatus());
        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        verify(catalogApi, never()).getSkuSummary(any());
    }

    @Test
    void recordTaxResultItemChangeWithReplacementInvoiceUpdatesSameOrderTotal() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID origInvoiceId = UUID.randomUUID();
        UUID repInvoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(origInvoiceId).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .paymentMethod("CREDIT").totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice origInvoice = SalesInvoice.builder().invoiceId(origInvoiceId)
                .orderId(orderId).invoiceType("STORE").status("ISSUED")
                .totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice repInvoice = SalesInvoice.builder().invoiceId(repInvoiceId)
                .orderId(orderId).originalInvoiceId(origInvoiceId)
                .invoiceType("REPLACEMENT").status("ISSUED")
                .totalAmount(new BigDecimal("250.00")).build();
        RecordOrderModificationTaxResultRequest body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("REP-001");
        body.setResultingInvoiceId(repInvoiceId);

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(repInvoiceId)).thenReturn(Optional.of(repInvoice));
        when(invoiceRepository.findByInvoiceIdForUpdate(origInvoiceId)).thenReturn(Optional.of(origInvoice));
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.recordTaxResult(requestId, body, actorId);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals(new BigDecimal("250.00"), order.getTotalAmount());
        assertEquals(new BigDecimal("250.00"), request.getPriceDifference());
    }

    @Test
    void recordTaxResultSynchronizesPaymentStatusAndSubtotalForIncreaseAndDecrease() {
        UUID actorId = UUID.randomUUID();

        // 1. PAID 200 -> REPLACEMENT 250 => PARTIALLY_PAID, subtotal +50
        UUID incRequestId = UUID.randomUUID();
        UUID incOrderId = UUID.randomUUID();
        UUID origInv1 = UUID.randomUUID();
        UUID repInv = UUID.randomUUID();
        OrderModificationRequest incReq = OrderModificationRequest.builder()
                .modificationRequestId(incRequestId).orderId(incOrderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(origInv1).build();
        Order paidOrder = Order.builder().orderId(incOrderId).orderStatus("PROCESSING")
                .paymentMethod("BANK_TRANSFER").paymentStatus("PAID")
                .subtotal(new BigDecimal("200.00")).totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice orig1 = SalesInvoice.builder().invoiceId(origInv1).orderId(incOrderId)
                .invoiceType("STORE").status("ISSUED").subtotal(new BigDecimal("200.00")).totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice rep1 = SalesInvoice.builder().invoiceId(repInv).orderId(incOrderId)
                .originalInvoiceId(origInv1).invoiceType("REPLACEMENT").status("ISSUED")
                .subtotal(new BigDecimal("250.00")).totalAmount(new BigDecimal("250.00")).build();
        RecordOrderModificationTaxResultRequest incBody = new RecordOrderModificationTaxResultRequest();
        incBody.setTaxResultReference("REP-INC-01");
        incBody.setResultingInvoiceId(repInv);

        when(requestRepository.findByIdForUpdate(incRequestId)).thenReturn(Optional.of(incReq));
        when(orderRepository.findByIdForUpdate(incOrderId)).thenReturn(Optional.of(paidOrder));
        when(deliveries.lockByOrderId(incOrderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(repInv)).thenReturn(Optional.of(rep1));
        when(invoiceRepository.findByInvoiceIdForUpdate(origInv1)).thenReturn(Optional.of(orig1));
        when(payments.getVerifiedPaymentSummary(incOrderId))
                .thenReturn(new VerifiedPaymentSummary(incOrderId, new BigDecimal("200.00")));
        when(mapper.toResponse(incReq)).thenReturn(new OrderModificationRequestResponse());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(incRequestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.recordTaxResult(incRequestId, incBody, actorId);

        assertEquals("PARTIALLY_PAID", paidOrder.getPaymentStatus());
        assertEquals(new BigDecimal("250.00"), paidOrder.getSubtotal());

        // 2. PARTIALLY_PAID 140/200 -> negative ADJUSTMENT -60 => PAID, subtotal 140
        UUID decRequestId = UUID.randomUUID();
        UUID decOrderId = UUID.randomUUID();
        UUID origInv2 = UUID.randomUUID();
        UUID adjInv = UUID.randomUUID();
        OrderModificationRequest decReq = OrderModificationRequest.builder()
                .modificationRequestId(decRequestId).orderId(decOrderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(origInv2).build();
        Order partialOrder = Order.builder().orderId(decOrderId).orderStatus("PROCESSING")
                .paymentMethod("BANK_TRANSFER").paymentStatus("PARTIALLY_PAID")
                .subtotal(new BigDecimal("200.00")).totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice adj = SalesInvoice.builder().invoiceId(adjInv).orderId(decOrderId)
                .originalInvoiceId(origInv2).invoiceType("ADJUSTMENT").status("ISSUED")
                .subtotal(new BigDecimal("-60.00")).totalAmount(new BigDecimal("-60.00")).build();
        RecordOrderModificationTaxResultRequest decBody = new RecordOrderModificationTaxResultRequest();
        decBody.setTaxResultReference("ADJ-DEC-01");
        decBody.setResultingInvoiceId(adjInv);

        when(requestRepository.findByIdForUpdate(decRequestId)).thenReturn(Optional.of(decReq));
        when(orderRepository.findByIdForUpdate(decOrderId)).thenReturn(Optional.of(partialOrder));
        when(deliveries.lockByOrderId(decOrderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(adjInv)).thenReturn(Optional.of(adj));
        when(payments.getVerifiedPaymentSummary(decOrderId))
                .thenReturn(new VerifiedPaymentSummary(decOrderId, new BigDecimal("140.00")));
        when(mapper.toResponse(decReq)).thenReturn(new OrderModificationRequestResponse());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(decRequestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.recordTaxResult(decRequestId, decBody, actorId);

        assertEquals("PAID", partialOrder.getPaymentStatus());
        assertEquals(new BigDecimal("140.00"), partialOrder.getSubtotal());
    }

    // =============================== sendResultEmail ===============================

    @Test
    void sendResultEmailPublishesEventForApprovedRequest() {
        UUID requestId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(UUID.randomUUID()).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.APPROVED)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        when(requestRepository.findById(requestId)).thenReturn(Optional.of(request));

        service.sendResultEmail(requestId, actorId);

        verify(events, atLeastOnce()).publishEvent((Object) any());
    }

    @Test
    void sendResultEmailRejectsPendingRequest() {
        UUID requestId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        when(requestRepository.findById(requestId)).thenReturn(Optional.of(request));

        assertThrows(AppException.class, () -> service.sendResultEmail(requestId, UUID.randomUUID()));
    }

    // =============================== detail ACCOUNTANT access ===============================

    @Test
    void detailBlocksAccountantFromViewingNonPendingCancelRequest() {
        UUID requestId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        when(requestRepository.findById(requestId)).thenReturn(Optional.of(request));

        AppException ex = assertThrows(AppException.class, () -> service.detail(requestId, true));
        assertEquals(CommonErrorCode.ACCESS_DENIED, ex.getErrorCode());
    }

    @Test
    void detailAllowsAccountantToViewPendingCancelRequest() {
        UUID requestId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        when(requestRepository.findById(requestId)).thenReturn(Optional.of(request));
        when(mapper.toResponse(request)).thenReturn(OrderModificationRequestResponse.builder().id(requestId).build());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        OrderModificationRequestResponse response = service.detail(requestId, true);
        assertEquals(requestId, response.getId());
    }

    // =============================== CREATE ===============================

    @Test
    void createAddressChangeSuccessfully() {
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING").build();

        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("ADDRESS_CHANGE")
                .customerReason("Need to change delivery address")
                .requestedDeliveryAddress("456 New Road").build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(requestRepository.save(any(OrderModificationRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mapper.toResponse(any(OrderModificationRequest.class)))
                .thenReturn(OrderModificationRequestResponse.builder().id(UUID.randomUUID()).build());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(any())).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        OrderModificationRequestResponse response = service.create(body, actorId);
        assertNotNull(response);
        verify(requestRepository).save(any(OrderModificationRequest.class));
        verify(events).publishEvent((Object) any());
    }

    @Test
    void customerCanRequestAddressChangeForPendingConfirmationOrder() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId)
                .orderStatus("PENDING_CONFIRMATION").build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(requestRepository.save(any(OrderModificationRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mapper.toResponse(any(OrderModificationRequest.class)))
                .thenReturn(OrderModificationRequestResponse.builder().id(UUID.randomUUID()).build());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(any())).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        OrderModificationRequestResponse response = service.createForCustomer(
                CreateOrderModificationRequest.builder()
                        .orderId(orderId)
                        .requestType("ADDRESS_CHANGE")
                        .customerReason("Update delivery location")
                        .requestedDeliveryAddress("456 New Road")
                        .build(),
                userId,
                customerId);

        assertNotNull(response);
        verify(requestRepository).save(any(OrderModificationRequest.class));
    }

    @Test
    void pendingBankTransferOrderCannotSubmitItemChangeRequest() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(UUID.randomUUID())
                .orderStatus("PENDING_CONFIRMATION").paymentMethod("BANK_TRANSFER")
                .paymentStatus("UNPAID").build();
        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("ITEM_CHANGE").customerReason("Change product")
                .items(List.of(CreateOrderModificationRequest.CreateOrderModificationItemRequest.builder()
                        .orderItemId(UUID.randomUUID()).changeAction("REMOVE").build()))
                .build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());

        AppException exception = assertThrows(AppException.class, () -> service.create(body, UUID.randomUUID()));

        assertEquals(OrderModificationErrorCode.PENDING_CONFIRMATION_ITEM_CHANGE_NOT_SUPPORTED,
                exception.getErrorCode());
        verify(requestRepository, never()).save(any(OrderModificationRequest.class));
    }

    @Test
    void pendingCashItemChangeUpdatesOrderLinesAndTotalsBeforeConfirmation() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PENDING_CONFIRMATION")
                .paymentMethod("CASH").paymentStatus("UNPAID")
                .subtotal(new BigDecimal("90.00")).discountAmount(new BigDecimal("10.00"))
                .shippingFee(new BigDecimal("5.00")).totalAmount(new BigDecimal("95.00")).build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(variantId)
                .quantity(new BigDecimal("2.00")).unitPrice(new BigDecimal("50.00"))
                .discountAmount(new BigDecimal("10.00")).lineTotal(new BigDecimal("90.00")).build();
        OrderModificationRequestItem requested = OrderModificationRequestItem.builder()
                .modificationRequestId(requestId).orderItemId(orderItemId).originalVariantId(variantId)
                .changeAction(OrderModificationItemAction.REDUCE).originalQuantity(new BigDecimal("2.00"))
                .requestedQuantity(BigDecimal.ONE).unitPriceSnapshot(new BigDecimal("50.00")).build();
        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Reduce quantity");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(requested));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.approve(requestId, approve, UUID.randomUUID(), true);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals(0, BigDecimal.ONE.compareTo(orderItem.getQuantity()));
        assertEquals(new BigDecimal("45.00"), orderItem.getLineTotal());
        assertEquals(new BigDecimal("45.00"), order.getSubtotal());
        assertEquals(new BigDecimal("5.00"), order.getDiscountAmount());
        assertEquals(new BigDecimal("50.00"), order.getTotalAmount());
        assertEquals(new BigDecimal("-45.00"), request.getPriceDifference());
    }

    @Test
    void pendingCashItemSwapUpdatesExistingLineWithoutLeavingZeroQuantityItem() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID oldVariantId = UUID.randomUUID();
        UUID newVariantId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PENDING_CONFIRMATION")
                .paymentMethod("CASH").paymentStatus("UNPAID").totalAmount(new BigDecimal("100.00")).build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(oldVariantId)
                .sku("OLD").productName("Old product").variantName("Old variant")
                .quantity(BigDecimal.ONE).unitPrice(new BigDecimal("100.00"))
                .discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("100.00")).build();
        OrderModificationRequestItem requested = OrderModificationRequestItem.builder()
                .modificationRequestId(requestId).orderItemId(orderItemId).originalVariantId(oldVariantId)
                .requestedVariantId(newVariantId).changeAction(OrderModificationItemAction.SWAP)
                .originalQuantity(BigDecimal.ONE).unitPriceSnapshot(new BigDecimal("100.00")).build();
        CatalogSkuSummaryDto replacement = CatalogSkuSummaryDto.builder().variantId(newVariantId)
                .sku("NEW").productName("New product").variantName("New variant")
                .sellingPrice(new BigDecimal("120.00")).status("ACTIVE").build();
        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Swap product");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(requested));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem));
        when(catalogApi.getSkuSummary(newVariantId)).thenReturn(Optional.of(replacement));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.approve(requestId, approve, UUID.randomUUID(), true);

        assertEquals(newVariantId, orderItem.getVariantId());
        assertEquals("NEW", orderItem.getSku());
        assertEquals(BigDecimal.ONE, orderItem.getQuantity());
        assertEquals(new BigDecimal("120.00"), order.getTotalAmount());
        assertEquals(new BigDecimal("20.00"), request.getPriceDifference());
        verify(orderItemRepository, never()).save(any(OrderItem.class));
    }

    @Test
    void pendingOrderFullCancellationIsApprovedForUc22Execution() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PENDING_CONFIRMATION")
                .paymentMethod("CASH").paymentStatus("UNPAID")
                .totalAmount(new BigDecimal("100.00")).build();
        ApproveOrderModificationRequest approve = new ApproveOrderModificationRequest();
        approve.setDecisionNote("Customer requested cancellation");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(mapper.toItemResponses(any())).thenReturn(List.of());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.approve(requestId, approve, UUID.randomUUID(), true);

        assertEquals(OrderModificationRequestStatus.APPROVED, request.getRequestStatus());
        assertEquals("PENDING_CONFIRMATION", order.getOrderStatus());
    }

    @Test
    void createFullCancellationSuccessfully() {
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING").build();

        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("FULL_CANCELLATION")
                .customerReason("Customer changed mind").build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(requestRepository.save(any(OrderModificationRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mapper.toResponse(any(OrderModificationRequest.class)))
                .thenReturn(OrderModificationRequestResponse.builder().id(UUID.randomUUID()).build());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(any())).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        OrderModificationRequestResponse response = service.create(body, actorId);
        assertNotNull(response);
        verify(requestRepository).save(any(OrderModificationRequest.class));
    }

    @Test
    void createItemChangeWithReduceSuccessfully() {
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING").build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(variantId)
                .quantity(new BigDecimal("5.00")).unitPrice(new BigDecimal("20.00")).build();

        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("ITEM_CHANGE")
                .customerReason("Reduce quantity")
                .items(List.of(CreateOrderModificationRequest.CreateOrderModificationItemRequest.builder()
                        .orderItemId(orderItemId).changeAction("REDUCE")
                        .requestedQuantity(new BigDecimal("2.00")).build()))
                .build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(requestRepository.save(any(OrderModificationRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem));
        when(itemRepository.save(any(OrderModificationRequestItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mapper.toResponse(any(OrderModificationRequest.class)))
                .thenReturn(OrderModificationRequestResponse.builder().id(UUID.randomUUID()).build());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        OrderModificationRequestResponse response = service.create(body, actorId);
        assertNotNull(response);
    }

    @Test
    void createBlocksDuplicateActiveRequest() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(UUID.randomUUID()).orderStatus("PROCESSING").build();

        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("ADDRESS_CHANGE")
                .customerReason("Change address")
                .requestedDeliveryAddress("123 Street").build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(true);

        assertThrows(AppException.class, () -> service.create(body, UUID.randomUUID()));
    }

    @Test
    void createBlocksDispatchedOrder() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(UUID.randomUUID()).orderStatus("PROCESSING").build();

        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("ADDRESS_CHANGE")
                .customerReason("Change address")
                .requestedDeliveryAddress("123 Street").build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        for (String status : List.of("DISPATCHED", "ASSIGNED", "IN_TRANSIT", "RESCHEDULED", "DELIVERED", "FAILED")) {
            when(deliveries.lockByOrderId(orderId)).thenReturn(List.of(
                    new OrderDeliverySnapshot(UUID.randomUUID(), orderId, null, status)));
            assertThrows(AppException.class, () -> service.create(body, UUID.randomUUID()), status);
        }
    }

    @Test
    void approveBlocksDeliveryStatesAfterDispatch() {
        UUID orderId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(UUID.randomUUID()).orderStatus("PROCESSING").build();
        OrderModificationRequest request = OrderModificationRequest.builder().modificationRequestId(requestId)
                .orderId(orderId).requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.FULL_CANCELLATION).build();
        ApproveOrderModificationRequest decision = new ApproveOrderModificationRequest();
        decision.setDecisionNote("Approve");
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        for (String status : List.of("DISPATCHED", "ASSIGNED", "IN_TRANSIT", "RESCHEDULED", "DELIVERED", "FAILED")) {
            when(deliveries.lockByOrderId(orderId)).thenReturn(List.of(
                    new OrderDeliverySnapshot(UUID.randomUUID(), orderId, null, status)));
            assertThrows(AppException.class, () -> service.approve(requestId, decision, UUID.randomUUID(), true), status);
        }
    }

    @Test
    void createSwapValidatesRequestedVariant() {
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID newVariantId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING").build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(variantId)
                .quantity(new BigDecimal("1.00")).unitPrice(new BigDecimal("100.00")).build();

        CatalogSkuSummaryDto newSku = CatalogSkuSummaryDto.builder().variantId(newVariantId)
                .sku("NEW-SKU").productName("New Product").variantName("New Variant")
                .sellingPrice(new BigDecimal("120.00")).status("ACTIVE").build();

        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("ITEM_CHANGE")
                .customerReason("Want different model")
                .items(List.of(CreateOrderModificationRequest.CreateOrderModificationItemRequest.builder()
                        .orderItemId(orderItemId).changeAction("SWAP")
                        .requestedVariantId(newVariantId).build()))
                .build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(requestRepository.save(any(OrderModificationRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem));
        when(catalogApi.getSkuSummary(newVariantId)).thenReturn(Optional.of(newSku));
        when(itemRepository.save(any(OrderModificationRequestItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mapper.toResponse(any(OrderModificationRequest.class)))
                .thenReturn(OrderModificationRequestResponse.builder().id(UUID.randomUUID()).build());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        OrderModificationRequestResponse response = service.create(body, actorId);
        assertNotNull(response);
        verify(catalogApi).getSkuSummary(newVariantId);
    }

    @Test
    void createRejectsRemovingEveryLineForStaffAndCustomer() {
        UUID orderId = UUID.randomUUID(), customerId = UUID.randomUUID();
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING").build();
        OrderItem a = OrderItem.builder().orderItemId(first).orderId(orderId).variantId(UUID.randomUUID())
                .quantity(BigDecimal.ONE).unitPrice(BigDecimal.TEN).build();
        OrderItem b = OrderItem.builder().orderItemId(second).orderId(orderId).variantId(UUID.randomUUID())
                .quantity(BigDecimal.ONE).unitPrice(BigDecimal.TEN).build();
        var body = CreateOrderModificationRequest.builder().orderId(orderId).requestType("ITEM_CHANGE")
                .customerReason("Remove all").items(List.of(
                        CreateOrderModificationRequest.CreateOrderModificationItemRequest.builder().orderItemId(first).changeAction("REMOVE").build(),
                        CreateOrderModificationRequest.CreateOrderModificationItemRequest.builder().orderItemId(second).changeAction("REMOVE").build())).build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(a, b));
        when(requestRepository.save(any(OrderModificationRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(itemRepository.save(any(OrderModificationRequestItem.class))).thenAnswer(inv -> inv.getArgument(0));
        AppException staff = assertThrows(AppException.class, () -> service.create(body, UUID.randomUUID()));
        AppException customer = assertThrows(AppException.class, () -> service.createForCustomer(body, UUID.randomUUID(), customerId));
        assertEquals(OrderModificationErrorCode.EMPTY_ORDER_NOT_ALLOWED, staff.getErrorCode());
        assertEquals(OrderModificationErrorCode.EMPTY_ORDER_NOT_ALLOWED, customer.getErrorCode());
    }

    @Test
    void createExplainsPickupAddressAndCurrentOrderStatus() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(UUID.randomUUID()).orderStatus("PROCESSING")
                .fulfillmentMethod("IN_STORE_PICKUP").build();
        var body = CreateOrderModificationRequest.builder().orderId(orderId).requestType("ADDRESS_CHANGE")
                .customerReason("Change").requestedDeliveryAddress("New address").build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        AppException pickup = assertThrows(AppException.class, () -> service.create(body, UUID.randomUUID()));
        assertEquals(OrderModificationErrorCode.PICKUP_ADDRESS_CHANGE_NOT_ALLOWED, pickup.getErrorCode());
        order.setOrderStatus("COMPLETED");
        AppException completed = assertThrows(AppException.class, () -> service.create(body, UUID.randomUUID()));
        assertTrue(completed.getMessage().contains("đã hoàn tất"));
    }

    @Test
    void createRemoveItemSuccessfully() {
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING").build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(variantId)
                .quantity(new BigDecimal("3.00")).unitPrice(new BigDecimal("50.00")).build();

        CreateOrderModificationRequest body = CreateOrderModificationRequest.builder()
                .orderId(orderId).requestType("ITEM_CHANGE")
                .customerReason("Remove this item")
                .items(List.of(CreateOrderModificationRequest.CreateOrderModificationItemRequest.builder()
                        .orderItemId(orderItemId).changeAction("REMOVE").build()))
                .build();

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(requestRepository.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(requestRepository.save(any(OrderModificationRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem, OrderItem.builder().orderItemId(UUID.randomUUID()).orderId(orderId).variantId(UUID.randomUUID()).quantity(BigDecimal.ONE).build()));
        when(itemRepository.save(any(OrderModificationRequestItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mapper.toResponse(any(OrderModificationRequest.class)))
                .thenReturn(OrderModificationRequestResponse.builder().id(UUID.randomUUID()).build());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        OrderModificationRequestResponse response = service.create(body, actorId);
        assertNotNull(response);
    }

    @Test
    void approveRejectsItemChangeWhenCreditOrderIncreaseExceedsLimit() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderItemId = UUID.randomUUID();
        UUID origVariantId = UUID.randomUUID();
        UUID newVariantId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(customerId)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .customerReason("Swap to pricier item").build();
        Order order = Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING")
                .orderChannel("COUNTER").paymentMethod("CREDIT").totalAmount(new BigDecimal("100.00")).build();
        OrderItem orderItem = OrderItem.builder().orderItemId(orderItemId).orderId(orderId).variantId(origVariantId)
                .quantity(new BigDecimal("1.00")).unitPrice(new BigDecimal("100.00"))
                .discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("100.00")).build();
        SalesInvoice draftInvoice = SalesInvoice.builder().invoiceId(UUID.randomUUID()).orderId(orderId)
                .invoiceType("STORE").status("DRAFT").totalAmount(new BigDecimal("100.00")).build();
        SalesInvoiceItem draftItem = SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID())
                .invoiceId(draftInvoice.getInvoiceId()).orderItemId(orderItemId).variantId(origVariantId)
                .quantity(new BigDecimal("1.00")).unitPrice(new BigDecimal("100.00"))
                .discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("100.00")).build();
        OrderModificationRequestItem modItem = OrderModificationRequestItem.builder()
                .orderItemId(orderItemId).originalVariantId(origVariantId).originalQuantity(new BigDecimal("1.00"))
                .unitPriceSnapshot(new BigDecimal("100.00")).changeAction(OrderModificationItemAction.SWAP)
                .requestedVariantId(newVariantId).requestedQuantity(new BigDecimal("1.00")).build();
        CatalogSkuSummaryDto newSku = CatalogSkuSummaryDto.builder().variantId(newVariantId)
                .sku("PRICIER").productName("Pricier SKU").variantName("V2")
                .sellingPrice(new BigDecimal("250.00")).status("ACTIVE").build();

        CreditControlService creditControlApi = org.mockito.Mockito.mock(CreditControlService.class);
        service.setCreditControlApi(creditControlApi);

        ApproveOrderModificationRequest body = new ApproveOrderModificationRequest();
        body.setDecisionNote("Approve swap");

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(draftInvoice));
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, BigDecimal.ZERO));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(modItem));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(orderItem));
        when(orderItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(invoiceItemRepository.findByInvoiceIdInForUpdate(List.of(draftInvoice.getInvoiceId())))
                .thenReturn(List.of(draftItem));
        when(catalogApi.getSkuSummary(newVariantId)).thenReturn(Optional.of(newSku));
        when(creditControlApi.authorize(any())).thenReturn(new CreditAuthorizationDecision(
                false, "CREDIT_LIMIT_EXCEEDED", new BigDecimal("50.00")));

        AppException thrown = assertThrows(AppException.class, () -> service.approve(requestId, body, actorId, true));
        assertEquals(SalesErrorCode.CREDIT_LIMIT_EXCEEDED, thrown.getErrorCode());
    }

    @Test
    void internalInvoiceCreditIncreaseFailsClosedWhenCreditCheckUnavailable() {
        UUID requestId=UUID.randomUUID(), orderId=UUID.randomUUID(), customerId=UUID.randomUUID();
        UUID itemId=UUID.randomUUID(), variant=UUID.randomUUID(), newVariant=UUID.randomUUID(), invoiceId=UUID.randomUUID();
        var request=OrderModificationRequest.builder().modificationRequestId(requestId).orderId(orderId).customerId(customerId)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW).requestType(OrderModificationRequestType.ITEM_CHANGE).build();
        var order=Order.builder().orderId(orderId).customerId(customerId).orderStatus("PROCESSING")
                .orderChannel("COUNTER").paymentMethod("CREDIT").totalAmount(new BigDecimal("100")).build();
        var item=OrderItem.builder().orderItemId(itemId).orderId(orderId).variantId(variant).quantity(BigDecimal.ONE)
                .unitPrice(new BigDecimal("100")).lineTotal(new BigDecimal("100")).build();
        var invoice=SalesInvoice.builder().invoiceId(invoiceId).orderId(orderId).invoiceType("STORE").status("ISSUED")
                .subtotal(new BigDecimal("100")).totalAmount(new BigDecimal("100")).build();
        var invoiceItem=SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId).orderItemId(itemId)
                .variantId(variant).quantity(BigDecimal.ONE).unitPrice(new BigDecimal("100")).lineTotal(new BigDecimal("100")).build();
        var change=OrderModificationRequestItem.builder().orderItemId(itemId).originalVariantId(variant).originalQuantity(BigDecimal.ONE)
                .changeAction(OrderModificationItemAction.SWAP).requestedVariantId(newVariant).build();
        var sku=CatalogSkuSummaryDto.builder().variantId(newVariant).sku("NEW").sellingPrice(new BigDecimal("200")).status("ACTIVE").build();
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(invoice));
        when(payments.getVerifiedPaymentSummary(orderId)).thenReturn(new VerifiedPaymentSummary(orderId,BigDecimal.ZERO));
        when(invoiceItemRepository.findByInvoiceIdInForUpdate(any())).thenReturn(List.of(invoiceItem));
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(change));
        when(orderItemRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(item));
        when(catalogApi.getSkuSummary(newVariant)).thenReturn(Optional.of(sku));
        var body=new ApproveOrderModificationRequest(); body.setDecisionNote("Approved");
        var ex=assertThrows(AppException.class, () -> service.approve(requestId,body,UUID.randomUUID(),true));
        assertEquals(OrderModificationErrorCode.CREDIT_CHECK_UNAVAILABLE,ex.getErrorCode());
        assertEquals("ISSUED",invoice.getStatus());
        verify(invoiceRepository, never()).saveAndFlush(any());
    }

    @Test
    void recordTaxResultSameOrderReplacementReconcilesAllocations() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID origInvoiceId = UUID.randomUUID();
        UUID repInvoiceId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(origInvoiceId).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .paymentMethod("BANK_TRANSFER").totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice origInvoice = SalesInvoice.builder().invoiceId(origInvoiceId)
                .orderId(orderId).invoiceType("STORE").status("ISSUED").totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice repInvoice = SalesInvoice.builder().invoiceId(repInvoiceId)
                .orderId(orderId).originalInvoiceId(origInvoiceId).invoiceType("REPLACEMENT")
                .status("ISSUED").totalAmount(new BigDecimal("200.00")).build();
        RecordOrderModificationTaxResultRequest body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("REP-SAME-01");
        body.setResultingInvoiceId(repInvoiceId);

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(repInvoiceId)).thenReturn(Optional.of(repInvoice));
        when(invoiceRepository.findByInvoiceIdForUpdate(origInvoiceId)).thenReturn(Optional.of(origInvoice));
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("200.00")));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.recordTaxResult(requestId, body, actorId);

        verify(paymentAllocations).reconcileOrderModification(new OrderModificationSettlementCommand(
                orderId, origInvoiceId, orderId, repInvoiceId, null, actorId,
                "Đối soát phân bổ theo UC-26 " + requestId));
    }

    @Test
    void recordTaxResultNegativeAdjustmentWithVerifiedRefundReconcilesSettlement() {
        UUID requestId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID origInvoiceId = UUID.randomUUID();
        UUID adjInvoiceId = UUID.randomUUID();
        UUID refundTxId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(requestId).orderId(orderId).customerId(UUID.randomUUID())
                .requestStatus(OrderModificationRequestStatus.PENDING_CANCEL)
                .requestType(OrderModificationRequestType.ITEM_CHANGE)
                .originalInvoiceId(origInvoiceId).refundTransactionId(refundTxId).build();
        Order order = Order.builder().orderId(orderId).orderStatus("PROCESSING")
                .paymentMethod("BANK_TRANSFER").totalAmount(new BigDecimal("200.00")).build();
        SalesInvoice adjInvoice = SalesInvoice.builder().invoiceId(adjInvoiceId)
                .orderId(orderId).originalInvoiceId(origInvoiceId).invoiceType("ADJUSTMENT")
                .status("ISSUED").totalAmount(new BigDecimal("-60.00")).build();
        RecordOrderModificationTaxResultRequest body = new RecordOrderModificationTaxResultRequest();
        body.setTaxResultReference("ADJ-REF-01");
        body.setResultingInvoiceId(adjInvoiceId);

        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(deliveries.lockByOrderId(orderId)).thenReturn(List.of());
        when(invoiceRepository.findByInvoiceIdForUpdate(adjInvoiceId)).thenReturn(Optional.of(adjInvoice));
        when(payments.findCustomerRefund(refundTxId)).thenReturn(Optional.of(
                new com.aquasuite.ims.dto.finance.response.RefundSettlementView(
                        refundTxId, orderId, new BigDecimal("60.00"), "VERIFIED")));
        when(payments.getVerifiedPaymentSummary(orderId))
                .thenReturn(new VerifiedPaymentSummary(orderId, new BigDecimal("200.00")));
        when(mapper.toResponse(request)).thenReturn(new OrderModificationRequestResponse());
        when(itemRepository.findByModificationRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(mapper.toItemResponses(any())).thenReturn(List.of());

        service.recordTaxResult(requestId, body, actorId);

        verify(paymentAllocations).reconcileOrderModification(new OrderModificationSettlementCommand(
                orderId, origInvoiceId, orderId, origInvoiceId, refundTxId, actorId,
                "Đối soát phân bổ theo UC-26 " + requestId));
    }
}
