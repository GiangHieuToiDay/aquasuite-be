package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.service.finance.CreditControlService;
import com.aquasuite.ims.service.finance.PaymentService;
import com.aquasuite.ims.service.finance.PaymentAllocationService;
import com.aquasuite.ims.dto.finance.command.CreditAuthorizationCommand;
import com.aquasuite.ims.dto.finance.command.OrderModificationSettlementCommand;
import com.aquasuite.ims.dto.finance.command.PendingCustomerRefundCommand;
import com.aquasuite.ims.dto.finance.response.CreditAuthorizationDecision;
import com.aquasuite.ims.service.fulfillment.DeliveryCodQueryService;
import com.aquasuite.ims.service.inventory.StockReservationService;
import com.aquasuite.ims.event.sales.OrderModificationRequestReviewedEvent;
import com.aquasuite.ims.event.sales.OrderModificationResultEmailRequestedEvent;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;
import com.aquasuite.ims.entity.sales.OrderModificationRequest;
import com.aquasuite.ims.entity.sales.OrderModificationRequestItem;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.enums.sales.OrderModificationItemAction;
import com.aquasuite.ims.enums.sales.OrderModificationRequestStatus;
import com.aquasuite.ims.enums.sales.OrderModificationRequestType;
import com.aquasuite.ims.enums.sales.PaymentMethod;
import com.aquasuite.ims.enums.sales.PaymentStatus;
import com.aquasuite.ims.enums.sales.OrderStatus;
import com.aquasuite.ims.enums.sales.SalesInvoiceStatus;
import com.aquasuite.ims.exception.sales.OrderModificationErrorCode;
import com.aquasuite.ims.exception.sales.SalesErrorCode;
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
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderModificationRequestServiceImpl {
    private final OrderModificationRequestRepository requestRepository;
    private final OrderModificationRequestItemRepository requestItemRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final SalesInvoiceRepository invoiceRepository;
    private final SalesInvoiceItemRepository invoiceItemRepository;
    private final OrderModificationRequestMapper mapper;
    private final DeliveryCodQueryService deliveries;
    private final PaymentService payments;
    private final PaymentAllocationService paymentAllocations;
    private final CatalogLookupService catalogApi;
    private final StockReservationService reservations;
    private final ApplicationEventPublisher events;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CreditControlService creditControlApi;

    void setCreditControlApi(CreditControlService creditControlApi) {
        this.creditControlApi = creditControlApi;
    }
    @Transactional(readOnly = true)
    public Page<OrderModificationRequestResponse> list(Pageable page, boolean accountantOnly) {
        Pageable safePage = com.aquasuite.ims.util.PageableUtils.sanitizePageable(
                page, java.util.Set.of("createdAt", "updatedAt", "requestStatus", "requestType"));
        Page<OrderModificationRequest> requests = accountantOnly
                ? requestRepository.findByRequestStatusOrderByCreatedAtDesc(OrderModificationRequestStatus.PENDING_CANCEL, safePage)
                : requestRepository.findAllByOrderByCreatedAtDesc(safePage);
        return requests.map(this::toResponse);
    }
    @Transactional(readOnly = true)
    public OrderModificationRequestResponse detail(UUID id, boolean accountantOnly) {
        OrderModificationRequest request = find(id);
        if (accountantOnly && request.getRequestStatus() != OrderModificationRequestStatus.PENDING_CANCEL) {
            throw new AppException(CommonErrorCode.ACCESS_DENIED);
        }
        return toResponse(request);
    }

    @Transactional(readOnly = true)
    public List<CustomerOrderModificationRequestResponse> listActiveForCustomer(UUID customerId) {
        List<OrderModificationRequestStatus> activeStatuses = List.of(
                OrderModificationRequestStatus.PENDING_REVIEW,
                OrderModificationRequestStatus.PENDING_CANCEL);
        return requestRepository
                .findByCustomerIdAndRequestStatusInOrderByCreatedAtDesc(customerId, activeStatuses)
                .stream()
                .map(request -> new CustomerOrderModificationRequestResponse(
                        request.getModificationRequestId(),
                        request.getOrderId(),
                        request.getRequestType(),
                        request.getRequestStatus(),
                        request.getCustomerReason(),
                        request.getCreatedAt()))
                .toList();
    }

    @Transactional
    public OrderModificationRequestResponse create(CreateOrderModificationRequest body, UUID actorId) {
        return create(body, actorId, null);
    }

    @Transactional
    public OrderModificationRequestResponse createForCustomer(
            CreateOrderModificationRequest body, UUID actorId, UUID customerId) {
        if (actorId == null || customerId == null) {
            throw new AppException(CommonErrorCode.ACCESS_DENIED);
        }
        return create(body, actorId, customerId);
    }

    private OrderModificationRequestResponse create(
            CreateOrderModificationRequest body, UUID actorId, UUID expectedCustomerId) {
        OrderModificationRequestType requestType = parseRequestType(body.getRequestType());

        Order order = orderRepository.findByIdForUpdate(body.getOrderId())
                .orElseThrow(() -> expectedCustomerId == null
                        ? new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE)
                        : new AppException(CommonErrorCode.ACCESS_DENIED));
        if (expectedCustomerId != null && !expectedCustomerId.equals(order.getCustomerId())) {
            throw new AppException(CommonErrorCode.ACCESS_DENIED);
        }

        boolean pendingConfirmation = OrderStatus.PENDING_CONFIRMATION.name()
                .equalsIgnoreCase(order.getOrderStatus());
        boolean processing = OrderStatus.PROCESSING.name().equalsIgnoreCase(order.getOrderStatus());
        boolean dispatched = deliveries.lockByOrderId(order.getOrderId()).stream()
                .map(delivery -> delivery.status() == null ? "" : delivery.status().toUpperCase())
                .anyMatch(status -> List.of("DISPATCHED", "ASSIGNED", "IN_TRANSIT", "RESCHEDULED", "DELIVERED", "FAILED").contains(status));
        if (dispatched) {
            throw new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE, "Đơn đã xác nhận xuất kho hoặc đang giao hàng nên không thể tạo yêu cầu đổi hoặc hủy.");
        }
        if (!pendingConfirmation && !processing) {
            throw ineligibleOrderStatus(order);
        }
        if (pendingConfirmation && requestType == OrderModificationRequestType.ITEM_CHANGE
                && (!PaymentMethod.CASH.name().equalsIgnoreCase(order.getPaymentMethod())
                || !PaymentStatus.UNPAID.name().equalsIgnoreCase(order.getPaymentStatus()))) {
            throw new AppException(OrderModificationErrorCode.PENDING_CONFIRMATION_ITEM_CHANGE_NOT_SUPPORTED);
        }

        // Block duplicate active requests
        if (requestRepository.existsByOrderIdAndRequestStatusIn(order.getOrderId(),
                List.of(OrderModificationRequestStatus.PENDING_REVIEW, OrderModificationRequestStatus.PENDING_CANCEL))) {
            throw new AppException(OrderModificationErrorCode.DUPLICATE_ACTIVE_REQUEST);
        }

        // Validate per request type
        if (requestType == OrderModificationRequestType.ADDRESS_CHANGE) {
            if ("IN_STORE_PICKUP".equalsIgnoreCase(order.getFulfillmentMethod())) {
                throw new AppException(OrderModificationErrorCode.PICKUP_ADDRESS_CHANGE_NOT_ALLOWED);
            }
            if (body.getRequestedDeliveryAddress() == null || body.getRequestedDeliveryAddress().isBlank()) {
                throw new AppException(OrderModificationErrorCode.ADDRESS_REQUIRED);
            }
        }

        BigDecimal priceDifference = BigDecimal.ZERO;
        List<OrderModificationRequestItem> savedItems = new ArrayList<>();

        if (requestType == OrderModificationRequestType.ITEM_CHANGE) {
            if (body.getItems() == null || body.getItems().isEmpty()) {
                throw new AppException(OrderModificationErrorCode.ITEMS_REQUIRED_FOR_ITEM_CHANGE);
            }

            Map<UUID, OrderItem> currentItems = orderItemRepository.findByOrderIdForUpdate(order.getOrderId()).stream()
                    .collect(Collectors.toMap(OrderItem::getOrderItemId, item -> item));

            // Build request first to get its ID
            OrderModificationRequest request = OrderModificationRequest.builder()
                    .modificationRequestId(UUID.randomUUID())
                    .orderId(order.getOrderId())
                    .customerId(order.getCustomerId())
                    .requestType(requestType)
                    .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                    .customerReason(body.getCustomerReason().trim())
                    .requestedDeliveryAddress(trimToNull(body.getRequestedDeliveryAddress()))
                    .requestedBy(actorId)
                    .priceDifference(BigDecimal.ZERO)
                    .createdAt(OffsetDateTime.now())
                    .updatedAt(OffsetDateTime.now())
                    .build();
            request = requestRepository.save(request);

            BigDecimal delta = BigDecimal.ZERO;
            HashSet<UUID> seen = new HashSet<>();
            for (CreateOrderModificationRequest.CreateOrderModificationItemRequest itemReq : body.getItems()) {
                OrderItem current = currentItems.get(itemReq.getOrderItemId());
                OrderModificationItemAction action = parseItemAction(itemReq.getChangeAction());

                if (!seen.add(itemReq.getOrderItemId()) || current == null
                        || !order.getOrderId().equals(current.getOrderId())
                        || current.getQuantity() == null || current.getQuantity().signum() <= 0) {
                    throw new AppException(OrderModificationErrorCode.INVALID_REQUESTED_ITEM);
                }
                if (pendingConfirmation && (current.getComboId() != null || current.getComboGroupId() != null)) {
                    throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
                }

                // Validate action-specific constraints
                if (action == OrderModificationItemAction.REDUCE) {
                    if (itemReq.getRequestedQuantity() == null || itemReq.getRequestedQuantity().signum() <= 0
                            || itemReq.getRequestedQuantity().compareTo(current.getQuantity()) >= 0) {
                        throw new AppException(OrderModificationErrorCode.INVALID_REQUESTED_ITEM, "Số lượng mới phải lớn hơn 0 và nhỏ hơn số lượng hiện tại. Nếu muốn bỏ dòng, hãy chọn Bỏ dòng hàng.");
                    }
                }
                if (action == OrderModificationItemAction.REMOVE) {
                    if (itemReq.getRequestedQuantity() != null && itemReq.getRequestedQuantity().signum() != 0) {
                        throw new AppException(OrderModificationErrorCode.INVALID_REQUESTED_ITEM, "Khi bỏ dòng hàng, số lượng còn lại phải bằng 0.");
                    }
                }
                if (action == OrderModificationItemAction.SWAP) {
                    if (itemReq.getRequestedVariantId() == null
                            || itemReq.getRequestedVariantId().equals(current.getVariantId())) {
                        throw new AppException(OrderModificationErrorCode.INVALID_REQUESTED_ITEM, "Vui lòng chọn SKU thay thế khác SKU hiện tại.");
                    }
                    CatalogSkuSummaryDto sku = catalogApi.getSkuSummary(itemReq.getRequestedVariantId())
                            .filter(s -> s.status() == null || "ACTIVE".equalsIgnoreCase(s.status()))
                            .orElseThrow(() -> new AppException(OrderModificationErrorCode.REPLACEMENT_SKU_NOT_FOUND));
                    delta = delta.add(lineTotal(amount(sku.sellingPrice()), current.getQuantity(), BigDecimal.ZERO)
                            .subtract(amount(current.getLineTotal())));
                }

                if (action == OrderModificationItemAction.REMOVE) {
                    delta = delta.subtract(amount(current.getLineTotal()));
                } else if (action == OrderModificationItemAction.REDUCE) {
                    BigDecimal requestedDiscount = proportionalDiscount(
                            current.getDiscountAmount(), itemReq.getRequestedQuantity(), current.getQuantity());
                    BigDecimal requestedTotal = lineTotal(
                            current.getUnitPrice(), itemReq.getRequestedQuantity(), requestedDiscount);
                    delta = delta.add(requestedTotal.subtract(amount(current.getLineTotal())));
                }

                OrderModificationRequestItem item = OrderModificationRequestItem.builder()
                        .modificationRequestItemId(UUID.randomUUID())
                        .modificationRequestId(request.getModificationRequestId())
                        .orderItemId(current.getOrderItemId())
                        .originalVariantId(current.getVariantId())
                        .requestedVariantId(action == OrderModificationItemAction.SWAP ? itemReq.getRequestedVariantId() : null)
                        .changeAction(action)
                        .originalQuantity(current.getQuantity())
                        .requestedQuantity(itemReq.getRequestedQuantity())
                        .unitPriceSnapshot(current.getUnitPrice())
                        .createdAt(OffsetDateTime.now())
                        .build();
                savedItems.add(requestItemRepository.save(item));
            }

            validateRemainingItems(savedItems, currentItems);
            priceDifference = delta;
            request.setPriceDifference(priceDifference);

            audit(actorId, request, "CREATED", request.getRequestStatus(), request.getRequestStatus(), request.getCustomerReason());
            return toResponseWithItems(request, savedItems);
        }

        // ADDRESS_CHANGE or FULL_CANCELLATION without items
        OrderModificationRequest request = OrderModificationRequest.builder()
                .modificationRequestId(UUID.randomUUID())
                .orderId(order.getOrderId())
                .customerId(order.getCustomerId())
                .requestType(requestType)
                .requestStatus(OrderModificationRequestStatus.PENDING_REVIEW)
                .customerReason(body.getCustomerReason().trim())
                .requestedDeliveryAddress(trimToNull(body.getRequestedDeliveryAddress()))
                .requestedBy(actorId)
                .priceDifference(priceDifference)
                .createdAt(OffsetDateTime.now())
                .updatedAt(OffsetDateTime.now())
                .build();
        request = requestRepository.save(request);

        audit(actorId, request, "CREATED", request.getRequestStatus(), request.getRequestStatus(), request.getCustomerReason());
        return toResponse(request);
    }
    @Transactional
    public OrderModificationRequestResponse reject(UUID id, ReviewOrderModificationRequest body, UUID actorId) {
        OrderModificationRequest request = lockReviewable(id);
        requireEligible(request);
        OrderModificationRequestStatus previous = request.getRequestStatus();
        request.setRequestStatus(OrderModificationRequestStatus.REJECTED);
        request.setDecisionNote(body.getDecisionNote().trim());
        request.setReviewedBy(actorId);
        request.setReviewedAt(OffsetDateTime.now());
        audit(actorId, request, "REJECTED", previous, request.getRequestStatus(), request.getDecisionNote());
        return toResponse(request);
    }
    @Transactional
    public OrderModificationRequestResponse approve(
            UUID id, ApproveOrderModificationRequest body, UUID actorId, boolean shopOwner
    ) {
        OrderModificationRequest request = lockReviewable(id);
        Order order = requireEligible(request);
        validateReviewerAuthority(request, shopOwner);
        validateAddress(request, body);

        request.setDecisionNote(body.getDecisionNote().trim());
        request.setRequestedDeliveryAddress(trimToNull(body.getRequestedDeliveryAddress()));
        request.setReplacementOrderId(body.getReplacementOrderId());
        request.setReviewedBy(actorId);
        request.setReviewedAt(OffsetDateTime.now());

        List<SalesInvoice> invoices = invoiceRepository.findByOrderIdForUpdate(order.getOrderId());
        BigDecimal verifiedAmount = amount(payments.getVerifiedPaymentSummary(order.getOrderId()).verifiedAmount());
        boolean taxLinked = invoices.stream().anyMatch(this::hasTaxInvoiceLink);
        boolean onlyDraftInvoices = invoices.stream()
                .filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .allMatch(invoice -> SalesInvoiceStatus.DRAFT.name().equalsIgnoreCase(invoice.getStatus()));
        boolean activeTaxLinked = invoices.stream()
                .filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .anyMatch(this::hasTaxInvoiceLink);
        boolean internalIssued = !activeTaxLinked && hasIssuedInternalInvoice(invoices);
        OrderModificationRequestStatus previous = request.getRequestStatus();

        boolean pendingConfirmation = OrderStatus.PENDING_CONFIRMATION.name()
                .equalsIgnoreCase(order.getOrderStatus());
        if (pendingConfirmation && request.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION) {
            if (!invoices.isEmpty()) {
                throw new AppException(OrderModificationErrorCode.DRAFT_INVOICE_REQUIRED);
            }
            request.setPriceDifference(PaymentStatus.PAID.name().equalsIgnoreCase(order.getPaymentStatus())
                    ? amount(order.getTotalAmount()).negate() : verifiedAmount.negate());
            request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        } else if (request.getRequestType() == OrderModificationRequestType.ADDRESS_CHANGE) {
            order.setDeliveryAddress(request.getRequestedDeliveryAddress());
            request.setPriceDifference(BigDecimal.ZERO);
            request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        } else if (pendingConfirmation && request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE) {
            if (!PaymentMethod.CASH.name().equalsIgnoreCase(order.getPaymentMethod())
                    || !PaymentStatus.UNPAID.name().equalsIgnoreCase(order.getPaymentStatus())
                    || verifiedAmount.signum() != 0) {
                throw new AppException(OrderModificationErrorCode.PENDING_CONFIRMATION_ITEM_CHANGE_NOT_SUPPORTED);
            }
            if (!invoices.isEmpty()) {
                throw new AppException(OrderModificationErrorCode.DRAFT_INVOICE_REQUIRED);
            }
            applyPendingConfirmationItemChange(order, request);
            request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        } else if (internalIssued && request.getRequestType() != OrderModificationRequestType.ADDRESS_CHANGE) {
            validateInternalInvoiceOperation(order, invoices);
            BigDecimal proposed = proposedTotal(request, order.getTotalAmount());
            if (request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE) {
                enforceIncrementalCreditLimitIfIncreased(order, amount(order.getTotalAmount()), proposed, true);
            }
            request.setApprovedOrderTotal(proposed);
            request.setPriceDifference(proposed.subtract(verifiedAmount));
            if (verifiedAmount.signum() > 0) {
                request.setRequestStatus(OrderModificationRequestStatus.PENDING_CANCEL);
                createRefundWhenRequired(request, order, proposed, verifiedAmount, actorId);
            } else {
                completeInternalInvoiceChange(order, request, actorId, invoices);
                request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
            }
        } else if (request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE
                && !taxLinked && verifiedAmount.signum() == 0) {
            if (invoices.isEmpty() || !onlyDraftInvoices) {
                throw new AppException(OrderModificationErrorCode.DRAFT_INVOICE_REQUIRED);
            }
            applyStoreOnlyItemChange(order, request, actorId, invoices);
            request.setPriceDifference(amount(order.getTotalAmount()).subtract(verifiedAmount));
            request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        } else if (requiresPendingCancellation(taxLinked, verifiedAmount)) {
            BigDecimal proposed = proposedTotal(request, order.getTotalAmount());
            if (request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE) {
                enforceIncrementalCreditLimitIfIncreased(order, amount(order.getTotalAmount()), proposed);
            }
            request.setPriceDifference(proposed.subtract(verifiedAmount));
            request.setApprovedOrderTotal(proposed);
            request.setRequestStatus(OrderModificationRequestStatus.PENDING_CANCEL);
            invoiceRepository.findElectronicallyIntegratedInvoicesByOrderId(order.getOrderId()).stream()
                    .findFirst().ifPresent(invoice -> request.setOriginalInvoiceId(invoice.getInvoiceId()));
            createRefundWhenRequired(request, order, proposed, verifiedAmount, actorId);
        } else if (request.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION) {
            if (!onlyDraftInvoices) {
                throw new AppException(OrderModificationErrorCode.DRAFT_INVOICE_REQUIRED);
            }
            request.setPriceDifference(verifiedAmount.negate());
            cancelOrder(order, request, actorId);
            request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        } else {
            order.setDeliveryAddress(request.getRequestedDeliveryAddress());
            request.setPriceDifference(amount(order.getTotalAmount()).subtract(verifiedAmount));
            request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        }

        audit(actorId, request, "APPROVED", previous, request.getRequestStatus(), request.getDecisionNote());
        return toResponse(request);
    }
    @Transactional
    public OrderModificationRequestResponse recordTaxResult(
            UUID id, RecordOrderModificationTaxResultRequest body, UUID actorId
    ) {
        OrderModificationRequest request = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.REQUEST_NOT_FOUND));
        if (request.getRequestStatus() != OrderModificationRequestStatus.PENDING_CANCEL) {
            throw new AppException(OrderModificationErrorCode.INVALID_REQUEST_STATE);
        }
        requireEligible(request);
        if (request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE
                && request.getApprovedOrderTotal() == null
                && !requestItemRepository.findByModificationRequestIdOrderByCreatedAtAsc(request.getModificationRequestId()).isEmpty()) {
            throw new AppException(OrderModificationErrorCode.APPROVED_SNAPSHOT_MISSING);
        }
        SalesInvoice resultInvoice = invoiceRepository.findByInvoiceIdForUpdate(body.getResultingInvoiceId())
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.RESULT_INVOICE_NOT_FOUND));
        if (!request.getOrderId().equals(resultInvoice.getOrderId())
                && (body.getReplacementOrderId() == null || !body.getReplacementOrderId().equals(resultInvoice.getOrderId()))) {
            throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
        }

        if (!request.getOrderId().equals(resultInvoice.getOrderId())
                && (!SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(resultInvoice.getStatus())
                    || request.getCustomerId() == null
                    || !request.getCustomerId().equals(resultInvoice.getCustomerId()))) {
            throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
        }
        if (request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE
                && request.getOrderId().equals(resultInvoice.getOrderId())
                && request.getApprovedOrderTotal() != null) {
            Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                    .orElseThrow(() -> new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE));
            BigDecimal delta;
            if ("ADJUSTMENT".equalsIgnoreCase(resultInvoice.getInvoiceType())) {
                delta = amount(resultInvoice.getTotalAmount());
            } else if ("REPLACEMENT".equalsIgnoreCase(resultInvoice.getInvoiceType())
                    && resultInvoice.getOriginalInvoiceId() != null) {
                SalesInvoice original = invoiceRepository.findByInvoiceIdForUpdate(resultInvoice.getOriginalInvoiceId())
                        .orElseThrow(() -> new AppException(OrderModificationErrorCode.RESULT_INVOICE_NOT_FOUND));
                delta = amount(resultInvoice.getTotalAmount()).subtract(amount(original.getTotalAmount()));
            } else {
                throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
            }
            if (amount(order.getTotalAmount()).add(delta).compareTo(request.getApprovedOrderTotal()) != 0) {
                throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
            }
        }
        if (request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE
                && request.getApprovedOrderTotal() != null
                && !request.getOrderId().equals(resultInvoice.getOrderId())) {
            Order replacement = orderRepository.findByIdForUpdate(resultInvoice.getOrderId())
                    .orElseThrow(() -> new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH));
            if (!request.getCustomerId().equals(replacement.getCustomerId())
                    || OrderStatus.CANCELLED.name().equalsIgnoreCase(replacement.getOrderStatus())
                    || amount(replacement.getTotalAmount()).compareTo(request.getApprovedOrderTotal()) != 0) {
                throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
            }
            var issued = invoiceRepository.findByOrderIdForUpdate(replacement.getOrderId()).stream()
                    .filter(invoice -> SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(invoice.getStatus())).toList();
            var replacedIds = issued.stream().filter(invoice -> "REPLACEMENT".equalsIgnoreCase(invoice.getInvoiceType()))
                    .map(SalesInvoice::getOriginalInvoiceId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
            BigDecimal invoiceTotal = issued.stream().filter(invoice -> !replacedIds.contains(invoice.getInvoiceId()))
                    .map(invoice -> amount(invoice.getTotalAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (issued.stream().noneMatch(invoice -> resultInvoice.getInvoiceId().equals(invoice.getInvoiceId()))
                    || invoiceTotal.add(amount(replacement.getShippingFee())).compareTo(request.getApprovedOrderTotal()) != 0) {
                throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
            }
        }
        if (SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(resultInvoice.getStatus())) {
            throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
        }
        if (request.getOriginalInvoiceId() != null && request.getOrderId().equals(resultInvoice.getOrderId())) {
            boolean adjustmentOrReplacement = "ADJUSTMENT".equalsIgnoreCase(resultInvoice.getInvoiceType())
                    || "REPLACEMENT".equalsIgnoreCase(resultInvoice.getInvoiceType());
            if (!SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(resultInvoice.getStatus())
                    || !adjustmentOrReplacement
                    || !request.getOriginalInvoiceId().equals(resultInvoice.getOriginalInvoiceId())) {
                throw new AppException(OrderModificationErrorCode.RESULT_INVOICE_MISMATCH);
            }
        }

        request.setTaxResultReference(body.getTaxResultReference().trim());
        request.setResultingInvoiceId(resultInvoice.getInvoiceId());
        request.setReplacementOrderId(body.getReplacementOrderId());
        if (refundIsStillPending(request)) {
            return toResponse(request);
        }

        reconcileVerifiedReceiptsForTaxResult(request, resultInvoice, actorId);

        OrderModificationRequestStatus previous = request.getRequestStatus();
        // FIX: Cancel original order when this is a FULL_CANCELLATION or has a replacement order
        if (request.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION
                || request.getReplacementOrderId() != null) {
            Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                    .orElseThrow(() -> new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE));
            cancelOrder(order, request, actorId);
        } else if (request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE) {
            Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                    .orElseThrow(() -> new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE));
            if (request.getApprovedOrderTotal() != null) {
                applyApprovedOrderItems(order, request, actorId);
            }
            synchronizeSameOrderInvoiceAdjustment(order, request, resultInvoice);
        }
        request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        audit(actorId, request, "TAX_RESULT_RECORDED", previous, request.getRequestStatus(), request.getTaxResultReference());
        return toResponse(request);
    }

    @Transactional
    public OrderModificationRequestResponse completeRefundOnlyCancellation(UUID id, UUID actorId) {
        OrderModificationRequest request = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.REQUEST_NOT_FOUND));
        boolean cancellation = request.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION;
        boolean itemChange = request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE;
        if (request.getRequestStatus() != OrderModificationRequestStatus.PENDING_CANCEL
                || (!cancellation && !itemChange) || request.getOriginalInvoiceId() != null
                || (cancellation && request.getRefundTransactionId() == null)) {
            throw new AppException(OrderModificationErrorCode.INVALID_REQUEST_STATE);
        }
        if (itemChange && request.getApprovedOrderTotal() == null) {
            throw new AppException(OrderModificationErrorCode.APPROVED_SNAPSHOT_MISSING);
        }
        Order order = requireEligible(request);
        var invoices = invoiceRepository.findByOrderIdForUpdate(order.getOrderId());
        boolean internalIssued = hasIssuedInternalInvoice(invoices);
        if (internalIssued) validateInternalInvoiceOperation(order, invoices);
        if (invoices.stream().filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                    .anyMatch(this::hasTaxInvoiceLink)
                || invoices.stream().anyMatch(invoice -> !SalesInvoiceStatus.DRAFT.name().equalsIgnoreCase(invoice.getStatus())
                    && !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus())
                    && !(internalIssued && SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(invoice.getStatus())))) {
            throw new AppException(OrderModificationErrorCode.DRAFT_INVOICE_REQUIRED);
        }
        if (request.getRefundTransactionId() != null) {
            var refund = payments.findCustomerRefund(request.getRefundTransactionId())
                    .orElseThrow(() -> new AppException(OrderModificationErrorCode.REFUND_NOT_FOUND));
            if (!order.getOrderId().equals(refund.orderId())) {
                throw new AppException(OrderModificationErrorCode.REFUND_NOT_FOUND);
            }
            if (!"VERIFIED".equalsIgnoreCase(refund.status())) {
                throw new AppException(OrderModificationErrorCode.REFUND_NOT_VERIFIED);
            }
        }
        if (internalIssued) {
            completeInternalInvoiceChange(order, request, actorId, invoices);
        } else if (cancellation) {
            cancelOrder(order, request, actorId);
        } else {
            applyStoreOnlyItemChange(order, request, actorId, invoices);
            if (amount(order.getTotalAmount()).compareTo(request.getApprovedOrderTotal()) != 0) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            BigDecimal verified = amount(payments.getVerifiedPaymentSummary(order.getOrderId()).verifiedAmount());
            order.setPaymentStatus(verified.signum() <= 0 ? PaymentStatus.UNPAID.name()
                    : verified.compareTo(amount(order.getTotalAmount())) >= 0
                        ? PaymentStatus.PAID.name() : PaymentStatus.PARTIALLY_PAID.name());
            request.setPriceDifference(amount(order.getTotalAmount()).subtract(verified));
        }
        request.setRequestStatus(OrderModificationRequestStatus.APPROVED);
        audit(actorId, request, "REFUND_COMPLETED", OrderModificationRequestStatus.PENDING_CANCEL,
                request.getRequestStatus(), "Verified refund");
        return toResponse(request);
    }

    private void applyApprovedOrderItems(Order order, OrderModificationRequest request, UUID actorId) {
        var changes = requestItemRepository.findByModificationRequestIdOrderByCreatedAtAsc(request.getModificationRequestId());
        if (changes.isEmpty()) throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        var currentItems = orderItemRepository.findByOrderIdForUpdate(order.getOrderId()).stream()
                .collect(Collectors.toMap(OrderItem::getOrderItemId, item -> item));
        validateRequestedItems(changes, currentItems, order.getOrderId());
        for (var change : changes) {
            var current = currentItems.get(change.getOrderItemId());
            if (amount(current.getUnitPrice()).compareTo(amount(change.getUnitPriceSnapshot())) != 0) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            if (change.getChangeAction() == OrderModificationItemAction.SWAP) {
                if (change.getApprovedUnitPrice() == null || change.getApprovedSku() == null) {
                    throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
                }
                var oldReservations = reservations.findByOrder(order.getOrderId()).stream()
                        .filter(reservation -> current.getOrderItemId().equals(reservation.orderItemId())).toList();
                releaseAllHeldReservations(oldReservations, request, actorId);
                BigDecimal quantity = current.getQuantity();
                current.setQuantity(BigDecimal.ZERO);
                current.setDiscountAmount(BigDecimal.ZERO);
                current.setLineTotal(BigDecimal.ZERO);
                var replacement = orderItemRepository.save(OrderItem.builder().orderItemId(UUID.randomUUID())
                        .orderId(order.getOrderId()).variantId(change.getRequestedVariantId()).sku(change.getApprovedSku())
                        .productName(change.getApprovedProductName()).variantName(change.getApprovedVariantName())
                        .quantity(quantity).unitPrice(change.getApprovedUnitPrice()).discountAmount(BigDecimal.ZERO)
                        .lineTotal(lineTotal(change.getApprovedUnitPrice(), quantity, BigDecimal.ZERO)).build());
                reallocateReleasedReservations(oldReservations, replacement, request, actorId);
            } else {
                BigDecimal retained = change.getChangeAction() == OrderModificationItemAction.REMOVE
                        ? BigDecimal.ZERO : change.getRequestedQuantity();
                BigDecimal oldQuantity = current.getQuantity();
                releaseHeldReservations(current.getOrderItemId(), oldQuantity.subtract(retained), request, actorId);
                BigDecimal discount = proportionalDiscount(current.getDiscountAmount(), retained, oldQuantity);
                current.setQuantity(retained);
                current.setDiscountAmount(discount);
                current.setLineTotal(lineTotal(current.getUnitPrice(), retained, discount));
            }
        }
    }

    private void synchronizeSameOrderInvoiceAdjustment(
            Order order, OrderModificationRequest request, SalesInvoice resultInvoice) {
        BigDecimal delta = BigDecimal.ZERO;
        BigDecimal subtotalDelta = BigDecimal.ZERO;
        BigDecimal discountDelta = BigDecimal.ZERO;
        if ("ADJUSTMENT".equalsIgnoreCase(resultInvoice.getInvoiceType())) {
            delta = amount(resultInvoice.getTotalAmount());
            subtotalDelta = amount(resultInvoice.getSubtotal());
            discountDelta = amount(resultInvoice.getDiscountAmount());
        } else if ("REPLACEMENT".equalsIgnoreCase(resultInvoice.getInvoiceType())) {
            UUID origId = resultInvoice.getOriginalInvoiceId() != null
                    ? resultInvoice.getOriginalInvoiceId()
                    : request.getOriginalInvoiceId();
            if (origId != null && !origId.equals(resultInvoice.getInvoiceId())) {
                SalesInvoice original = invoiceRepository.findByInvoiceIdForUpdate(origId)
                        .orElseThrow(() -> new AppException(OrderModificationErrorCode.RESULT_INVOICE_NOT_FOUND));
                delta = amount(resultInvoice.getTotalAmount()).subtract(amount(original.getTotalAmount()));
                subtotalDelta = amount(resultInvoice.getSubtotal()).subtract(amount(original.getSubtotal()));
                discountDelta = amount(resultInvoice.getDiscountAmount()).subtract(amount(original.getDiscountAmount()));
            }
        }
        BigDecimal previousTotal = amount(order.getTotalAmount());
        BigDecimal newTotal = previousTotal.add(delta).max(BigDecimal.ZERO);
        enforceIncrementalCreditLimitIfIncreased(order, previousTotal, newTotal);
        if (order.getSubtotal() != null) {
            order.setSubtotal(amount(order.getSubtotal()).add(subtotalDelta).max(BigDecimal.ZERO));
        }
        if (order.getDiscountAmount() != null) {
            order.setDiscountAmount(amount(order.getDiscountAmount()).add(discountDelta).max(BigDecimal.ZERO));
        }
        order.setTotalAmount(newTotal);
        if (order.getRemainingDebtAmount() != null || order.getDepositAmount() != null) {
            order.setRemainingDebtAmount(newTotal.subtract(amount(order.getDepositAmount())).max(BigDecimal.ZERO));
        }
        order.setUpdatedAt(OffsetDateTime.now());
        BigDecimal verifiedAmount = amount(payments.getVerifiedPaymentSummary(order.getOrderId()).verifiedAmount());
        request.setPriceDifference(newTotal.subtract(verifiedAmount));
        if (verifiedAmount.signum() <= 0) {
            order.setPaymentStatus(PaymentStatus.UNPAID.name());
        } else if (verifiedAmount.compareTo(newTotal) >= 0) {
            order.setPaymentStatus(PaymentStatus.PAID.name());
        } else {
            order.setPaymentStatus(PaymentStatus.PARTIALLY_PAID.name());
        }
    }

    private void reconcileVerifiedReceiptsForTaxResult(
            OrderModificationRequest request, SalesInvoice resultInvoice, UUID actorId
    ) {
        if (request.getOriginalInvoiceId() == null) return;
        boolean fullCancellation = request.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION;
        boolean replacementOrder = request.getReplacementOrderId() != null;
        boolean sameOrderReplacement = "REPLACEMENT".equalsIgnoreCase(resultInvoice.getInvoiceType())
                && request.getOrderId().equals(resultInvoice.getOrderId())
                && !request.getOriginalInvoiceId().equals(resultInvoice.getInvoiceId());
        boolean negativeAdjustmentWithRefund = request.getRequestType() == OrderModificationRequestType.ITEM_CHANGE
                && "ADJUSTMENT".equalsIgnoreCase(resultInvoice.getInvoiceType())
                && amount(resultInvoice.getTotalAmount()).signum() < 0
                && request.getOrderId().equals(resultInvoice.getOrderId())
                && request.getRefundTransactionId() != null;
        if (!fullCancellation && !replacementOrder && !sameOrderReplacement && !negativeAdjustmentWithRefund) {
            return;
        }
        UUID targetOrderId = fullCancellation ? null : resultInvoice.getOrderId();
        UUID targetInvoiceId = fullCancellation
                ? null
                : (negativeAdjustmentWithRefund ? request.getOriginalInvoiceId() : resultInvoice.getInvoiceId());
        paymentAllocations.reconcileOrderModification(new OrderModificationSettlementCommand(
                request.getOrderId(), request.getOriginalInvoiceId(),
                targetOrderId, targetInvoiceId,
                request.getRefundTransactionId(), actorId,
                "Đối soát phân bổ theo UC-26 " + request.getModificationRequestId()
        ));
    }
    @Transactional
    public void sendResultEmail(UUID requestId, UUID actorId) {
        OrderModificationRequest request = find(requestId);
        if (request.getRequestStatus() == OrderModificationRequestStatus.PENDING_REVIEW
                || request.getRequestStatus() == OrderModificationRequestStatus.PENDING_CANCEL) {
            throw new AppException(OrderModificationErrorCode.INVALID_REQUEST_STATE);
        }
        events.publishEvent(new OrderModificationResultEmailRequestedEvent(
                UUID.randomUUID(), request.getModificationRequestId(), request.getCustomerId(), Instant.now()));
        audit(actorId, request, "RESULT_EMAIL_REQUESTED", request.getRequestStatus(), request.getRequestStatus(),
                "Customer result email accepted for delivery");
    }

    private void validateReviewerAuthority(OrderModificationRequest request, boolean shopOwner) {
        if (!shopOwner && request.getRequestType() != OrderModificationRequestType.ADDRESS_CHANGE) {
            throw new AppException(OrderModificationErrorCode.OWNER_APPROVAL_REQUIRED);
        }
    }

    private void validateAddress(OrderModificationRequest request, ApproveOrderModificationRequest body) {
        if (request.getRequestType() == OrderModificationRequestType.ADDRESS_CHANGE
                && (body.getRequestedDeliveryAddress() == null || body.getRequestedDeliveryAddress().isBlank())) {
            throw new AppException(OrderModificationErrorCode.ADDRESS_REQUIRED);
        }
    }

    private boolean requiresPendingCancellation(boolean taxLinked, BigDecimal verifiedAmount) {
        return taxLinked || verifiedAmount.signum() > 0;
    }

    private void applyStoreOnlyItemChange(
            Order order, OrderModificationRequest request, UUID actorId, List<SalesInvoice> invoices
    ) {
        applyStoreOnlyItemChange(order, request, actorId, invoices, Map.of());
    }

    private void applyStoreOnlyItemChange(
            Order order, OrderModificationRequest request, UUID actorId, List<SalesInvoice> invoices,
            Map<UUID, UUID> originalInvoiceIds
    ) {
        List<OrderModificationRequestItem> requestedItems = requestItemRepository
                .findByModificationRequestIdOrderByCreatedAtAsc(request.getModificationRequestId());
        if (requestedItems.isEmpty()) {
            throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        }
        Map<UUID, OrderItem> currentItems = orderItemRepository.findByOrderIdForUpdate(order.getOrderId()).stream()
                .collect(Collectors.toMap(OrderItem::getOrderItemId, item -> item));
        validateRequestedItems(requestedItems, currentItems, order.getOrderId());

        List<UUID> invoiceIds = invoices.stream()
                .filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .map(SalesInvoice::getInvoiceId)
                .toList();
        if (invoiceIds.isEmpty()) {
            throw new AppException(OrderModificationErrorCode.DRAFT_INVOICE_REQUIRED);
        }
        List<SalesInvoiceItem> invoiceItems = invoiceItemRepository.findByInvoiceIdInForUpdate(invoiceIds);
        Map<UUID, List<SalesInvoiceItem>> byOrderItem = invoiceItems.stream()
                .collect(Collectors.groupingBy(SalesInvoiceItem::getOrderItemId));
        List<SalesInvoiceItem> toDelete = new ArrayList<>();
        Set<UUID> changedInvoiceIds = new HashSet<>();
        for (OrderModificationRequestItem requested : requestedItems) {
            OrderItem current = currentItems.get(requested.getOrderItemId());
            List<SalesInvoiceItem> affectedInvoiceItems = byOrderItem.getOrDefault(current.getOrderItemId(), List.of());
            if (affectedInvoiceItems.isEmpty()) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            if (requested.getChangeAction() == OrderModificationItemAction.SWAP) {
                affectedInvoiceItems.forEach(item -> changedInvoiceIds.add(item.getInvoiceId()));
            } else {
                BigDecimal remaining = requested.getChangeAction() == OrderModificationItemAction.REMOVE
                        ? current.getQuantity() : current.getQuantity().subtract(requested.getRequestedQuantity());
                for (SalesInvoiceItem item : affectedInvoiceItems.stream().sorted(Comparator.comparing(
                        (SalesInvoiceItem row) -> originalInvoiceIds.getOrDefault(row.getInvoiceId(), row.getInvoiceId()))
                        .reversed()).toList()) {
                    if (remaining.signum() <= 0) break;
                    changedInvoiceIds.add(item.getInvoiceId());
                    remaining = remaining.subtract(item.getQuantity()).max(BigDecimal.ZERO);
                }
            }
            switch (requested.getChangeAction()) {
                case REMOVE, REDUCE -> reduceOrRemoveLine(
                        current, requested, affectedInvoiceItems, toDelete, request, actorId, originalInvoiceIds);
                case SWAP -> swapLine(current, requested, affectedInvoiceItems, order, request, actorId);
            }
        }
        if (!toDelete.isEmpty()) {
            invoiceItemRepository.deleteAll(toDelete);
            invoiceItemRepository.flush();
        }
        recalculateDraftInvoicesAndOrder(order, invoices, invoiceIds,
                originalInvoiceIds.isEmpty() ? null : changedInvoiceIds, actorId);
    }

    private void validateRequestedItems(
            List<OrderModificationRequestItem> requestedItems, Map<UUID, OrderItem> currentItems, UUID orderId
    ) {
        HashSet<UUID> seen = new HashSet<>();
        for (OrderModificationRequestItem requested : requestedItems) {
            OrderItem current = currentItems.get(requested.getOrderItemId());
            if (!seen.add(requested.getOrderItemId()) || current == null || !orderId.equals(current.getOrderId())
                    || !requested.getOriginalVariantId().equals(current.getVariantId())
                    || current.getQuantity() == null || current.getQuantity().signum() <= 0
                    || requested.getOriginalQuantity().compareTo(current.getQuantity()) != 0) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            if (requested.getChangeAction() == OrderModificationItemAction.REDUCE
                    && (requested.getRequestedQuantity() == null || requested.getRequestedQuantity().signum() <= 0
                    || requested.getRequestedQuantity().compareTo(current.getQuantity()) >= 0)) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            if (requested.getChangeAction() == OrderModificationItemAction.REMOVE
                    && requested.getRequestedQuantity() != null && requested.getRequestedQuantity().signum() != 0) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            if (requested.getChangeAction() == OrderModificationItemAction.SWAP
                    && (requested.getRequestedVariantId() == null || requested.getRequestedVariantId().equals(current.getVariantId())
                    || (requested.getRequestedQuantity() != null
                    && requested.getRequestedQuantity().compareTo(current.getQuantity()) != 0))) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
        }
        validateRemainingItems(requestedItems, currentItems);
    }

    private void validateRemainingItems(List<OrderModificationRequestItem> changes, Map<UUID, OrderItem> currentItems) {
        Set<UUID> removed = changes.stream()
                .filter(item -> item.getChangeAction() == OrderModificationItemAction.REMOVE)
                .map(OrderModificationRequestItem::getOrderItemId).collect(Collectors.toSet());
        boolean hasRemaining = currentItems.values().stream()
                .anyMatch(item -> item.getQuantity() != null && item.getQuantity().signum() > 0
                        && !removed.contains(item.getOrderItemId()));
        if (!hasRemaining) throw new AppException(OrderModificationErrorCode.EMPTY_ORDER_NOT_ALLOWED);
    }

    private void reduceOrRemoveLine(
            OrderItem current, OrderModificationRequestItem requested, List<SalesInvoiceItem> affectedInvoiceItems,
            List<SalesInvoiceItem> toDelete, OrderModificationRequest request, UUID actorId,
            Map<UUID, UUID> originalInvoiceIds
    ) {
        BigDecimal requestedQuantity = requested.getChangeAction() == OrderModificationItemAction.REMOVE
                ? BigDecimal.ZERO : requested.getRequestedQuantity();
        BigDecimal decrease = current.getQuantity().subtract(requestedQuantity);
        BigDecimal pendingDecrease = decrease;
        for (SalesInvoiceItem invoiceItem : affectedInvoiceItems.stream()
                .sorted(Comparator.comparing((SalesInvoiceItem item) ->
                        originalInvoiceIds.getOrDefault(item.getInvoiceId(), item.getInvoiceId())).reversed()).toList()) {
            if (pendingDecrease.signum() == 0) {
                break;
            }
            BigDecimal moved = invoiceItem.getQuantity().min(pendingDecrease);
            BigDecimal remaining = invoiceItem.getQuantity().subtract(moved);
            if (remaining.signum() == 0) {
                toDelete.add(invoiceItem);
            } else {
                BigDecimal newDiscount = proportionalDiscount(invoiceItem.getDiscountAmount(), remaining, invoiceItem.getQuantity());
                invoiceItem.setQuantity(remaining);
                invoiceItem.setDiscountAmount(newDiscount);
                invoiceItem.setLineTotal(lineTotal(invoiceItem.getUnitPrice(), remaining, newDiscount));
            }
            pendingDecrease = pendingDecrease.subtract(moved);
        }
        if (pendingDecrease.signum() != 0) {
            throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        }
        releaseHeldReservations(current.getOrderItemId(), decrease, request, actorId);
        BigDecimal newDiscount = proportionalDiscount(current.getDiscountAmount(), requestedQuantity, current.getQuantity());
        current.setQuantity(requestedQuantity);
        current.setDiscountAmount(newDiscount);
        current.setLineTotal(lineTotal(current.getUnitPrice(), requestedQuantity, newDiscount));
    }

    private void swapLine(
            OrderItem oldLine, OrderModificationRequestItem requested, List<SalesInvoiceItem> affectedInvoiceItems,
            Order order, OrderModificationRequest request, UUID actorId
    ) {
        CatalogSkuSummaryDto replacement = requested.getApprovedUnitPrice() != null
                ? CatalogSkuSummaryDto.builder().variantId(requested.getRequestedVariantId())
                    .sku(requested.getApprovedSku()).productName(requested.getApprovedProductName())
                    .variantName(requested.getApprovedVariantName()).sellingPrice(requested.getApprovedUnitPrice()).build()
                : catalogApi.getSkuSummary(requested.getRequestedVariantId())
                    .filter(sku -> sku.status() == null || "ACTIVE".equalsIgnoreCase(sku.status()))
                    .orElseThrow(() -> new AppException(OrderModificationErrorCode.REPLACEMENT_SKU_NOT_FOUND));
        BigDecimal quantity = oldLine.getQuantity();
        List<StockReservationService.Reservation> oldReservations = reservations.findByOrder(order.getOrderId()).stream()
                .filter(reservation -> oldLine.getOrderItemId().equals(reservation.orderItemId())).toList();
        releaseAllHeldReservations(oldReservations, request, actorId);
        oldLine.setQuantity(BigDecimal.ZERO);
        oldLine.setDiscountAmount(BigDecimal.ZERO);
        oldLine.setLineTotal(BigDecimal.ZERO);

        OrderItem replacementLine = orderItemRepository.save(OrderItem.builder()
                .orderItemId(UUID.randomUUID()).orderId(order.getOrderId()).variantId(replacement.variantId())
                .sku(replacement.sku()).productName(replacement.productName() != null
                        ? replacement.productName() : replacement.variantName())
                .variantName(replacement.variantName()).quantity(quantity).unitPrice(amount(replacement.sellingPrice()))
                .discountAmount(BigDecimal.ZERO)
                .lineTotal(lineTotal(amount(replacement.sellingPrice()), quantity, BigDecimal.ZERO)).build());
        for (SalesInvoiceItem invoiceItem : affectedInvoiceItems) {
            invoiceItem.setOrderItemId(replacementLine.getOrderItemId());
            invoiceItem.setVariantId(replacement.variantId());
            invoiceItem.setDescription(description(replacementLine));
            invoiceItem.setUnitPrice(amount(replacement.sellingPrice()));
            invoiceItem.setDiscountAmount(BigDecimal.ZERO);
            invoiceItem.setLineTotal(lineTotal(invoiceItem.getUnitPrice(), invoiceItem.getQuantity(), BigDecimal.ZERO));
        }
        reallocateReleasedReservations(oldReservations, replacementLine, request, actorId);
    }

    private void releaseHeldReservations(
            UUID orderItemId, BigDecimal requestedRelease, OrderModificationRequest request, UUID actorId
    ) {
        BigDecimal remaining = requestedRelease;
        for (StockReservationService.Reservation reservation : reservations.findByOrder(request.getOrderId())) {
            if (!orderItemId.equals(reservation.orderItemId()) || remaining.signum() == 0) {
                continue;
            }
            BigDecimal release = reservation.heldQty().min(remaining);
            if (release.signum() > 0) {
                reservations.release(new StockReservationService.Release(
                        deterministicId(request, "release", reservation.reservationId()), reservation.reservationId(), release,
                        "Approved UC-26 item reduction " + request.getModificationRequestId(), actorId));
                remaining = remaining.subtract(release);
            }
        }
    }

    private void releaseAllHeldReservations(
            Collection<StockReservationService.Reservation> reservationsToRelease, OrderModificationRequest request, UUID actorId
    ) {
        for (StockReservationService.Reservation reservation : reservationsToRelease) {
            if (reservation.heldQty().signum() > 0) {
                reservations.release(new StockReservationService.Release(
                        deterministicId(request, "swap-release", reservation.reservationId()), reservation.reservationId(),
                        reservation.heldQty(), "Approved UC-26 item swap " + request.getModificationRequestId(), actorId));
            }
        }
    }

    private void reallocateReleasedReservations(
            List<StockReservationService.Reservation> oldReservations, OrderItem replacementLine,
            OrderModificationRequest request, UUID actorId
    ) {
        for (StockReservationService.Reservation oldReservation : oldReservations) {
            if (oldReservation.heldQty().signum() <= 0) continue;
            reservations.reserve(new StockReservationService.Reserve(
                    deterministicId(request, "swap-reserve", oldReservation.reservationId()), replacementLine.getOrderId(),
                    replacementLine.getOrderItemId(), replacementLine.getVariantId(), oldReservation.warehouseCode(),
                    oldReservation.heldQty(), actorId));
        }
    }

    private void recalculateDraftInvoicesAndOrder(Order order, List<SalesInvoice> invoices, List<UUID> invoiceIds,
            Set<UUID> changedInvoiceIds, UUID actorId) {
        Map<UUID, List<SalesInvoiceItem>> itemsByInvoice = invoiceItemRepository.findByInvoiceIdInForUpdate(invoiceIds).stream()
                .collect(Collectors.groupingBy(SalesInvoiceItem::getInvoiceId));
        for (SalesInvoice invoice : invoices) {
            if (SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus())) {
                continue;
            }
            if (changedInvoiceIds != null && !changedInvoiceIds.contains(invoice.getInvoiceId())) continue;
            List<SalesInvoiceItem> items = itemsByInvoice.getOrDefault(invoice.getInvoiceId(), List.of());
            if (items.isEmpty()) {
                if (changedInvoiceIds != null && ("INTERNAL_REPLACEMENT".equalsIgnoreCase(invoice.getInvoiceType())
                        || SalesInvoiceStatus.DRAFT.name().equalsIgnoreCase(invoice.getStatus()))) {
                    invoice.setStatus(SalesInvoiceStatus.CANCELLED.name());
                    invoice.setCancelledBy(actorId);
                    invoice.setCancelledAt(OffsetDateTime.now());
                    continue;
                }
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            BigDecimal subtotal = items.stream().map(item -> amount(item.getLineTotal())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal originalSubtotal = amount(invoice.getSubtotal());
            BigDecimal originalDiscount = amount(invoice.getDiscountAmount());
            BigDecimal discount = originalSubtotal.signum() > 0 && subtotal.compareTo(originalSubtotal) < 0
                    ? proportionalDiscount(originalDiscount, subtotal, originalSubtotal)
                    : originalDiscount;
            discount = discount.min(subtotal).max(BigDecimal.ZERO);
            BigDecimal tax = calculateInvoiceTax(items, subtotal, discount);
            invoice.setSubtotal(subtotal);
            invoice.setDiscountAmount(discount);
            invoice.setTaxAmount(tax);
            invoice.setTotalAmount(subtotal.subtract(discount).max(BigDecimal.ZERO).add(tax));
        }
        List<OrderItem> currentItems = orderItemRepository.findByOrderIdForUpdate(order.getOrderId());
        BigDecimal subtotal = currentItems.stream().map(item -> amount(item.getLineTotal())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal invoiceDiscount = invoices.stream().filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .map(invoice -> amount(invoice.getDiscountAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal previousTotal = amount(order.getTotalAmount());
        BigDecimal total = invoices.stream().filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .map(invoice -> amount(invoice.getTotalAmount())).reduce(BigDecimal.ZERO, BigDecimal::add)
                .add(amount(order.getShippingFee()));
        enforceIncrementalCreditLimitIfIncreased(order, previousTotal, total, changedInvoiceIds != null);
        order.setSubtotal(subtotal);
        order.setDiscountAmount(currentItems.stream().map(item -> amount(item.getDiscountAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).add(invoiceDiscount));
        order.setTotalAmount(total);
        if (order.getRemainingDebtAmount() != null || order.getDepositAmount() != null) {
            order.setRemainingDebtAmount(total.subtract(amount(order.getDepositAmount())).max(BigDecimal.ZERO));
        }
    }

    private BigDecimal calculateInvoiceTax(List<SalesInvoiceItem> items, BigDecimal subtotal, BigDecimal discount) {
        if (subtotal.signum() <= 0) return BigDecimal.ZERO;
        BigDecimal remainingDiscount = discount;
        BigDecimal remainingSubtotal = subtotal;
        BigDecimal totalTax = BigDecimal.ZERO;
        for (SalesInvoiceItem item : items) {
            BigDecimal line = amount(item.getLineTotal()).max(BigDecimal.ZERO);
            BigDecimal lineDiscount = remainingSubtotal.signum() == 0 ? BigDecimal.ZERO
                    : remainingDiscount.multiply(line).divide(remainingSubtotal, 2, RoundingMode.HALF_UP)
                            .min(line).min(remainingDiscount);
            remainingDiscount = remainingDiscount.subtract(lineDiscount);
            remainingSubtotal = remainingSubtotal.subtract(line);
            totalTax = totalTax.add(line.subtract(lineDiscount).multiply(amount(item.getTaxRate()))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
        }
        return totalTax;
    }

    private void enforceIncrementalCreditLimitIfIncreased(
            Order order, BigDecimal previousTotal, BigDecimal newTotal
    ) {
        enforceIncrementalCreditLimitIfIncreased(order, previousTotal, newTotal, false);
    }

    private void enforceIncrementalCreditLimitIfIncreased(
            Order order, BigDecimal previousTotal, BigDecimal newTotal, boolean requireCreditCheck
    ) {
        if (!PaymentMethod.CREDIT.name().equalsIgnoreCase(order.getPaymentMethod())
                || OrderStatus.DRAFT.name().equalsIgnoreCase(order.getOrderStatus())
                || OrderStatus.CANCELLED.name().equalsIgnoreCase(order.getOrderStatus())) {
            return;
        }
        BigDecimal delta = newTotal.subtract(previousTotal);
        if (delta.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        if (creditControlApi == null) {
            if (requireCreditCheck) throw new AppException(OrderModificationErrorCode.CREDIT_CHECK_UNAVAILABLE);
            return;
        }
        CreditAuthorizationDecision decision = creditControlApi.authorize(new CreditAuthorizationCommand(
                order.getCustomerId(), order.getOrderId(), order.getOrderChannel(), delta));
        if (decision == null && requireCreditCheck) {
            throw new AppException(OrderModificationErrorCode.CREDIT_CHECK_UNAVAILABLE);
        }
        if (decision != null && !decision.approved()) {
            throw new AppException(SalesErrorCode.CREDIT_LIMIT_EXCEEDED);
        }
    }

    private void createRefundWhenRequired(
            OrderModificationRequest request, Order order, BigDecimal newTotal, BigDecimal verifiedAmount, UUID actorId
    ) {
        if (newTotal.compareTo(verifiedAmount) < 0 && request.getRefundTransactionId() == null) {
            request.setRefundTransactionId(payments.createPendingCustomerRefund(new PendingCustomerRefundCommand(
                    request.getCustomerId(), order.getOrderId(), request.getOriginalInvoiceId(),
                    verifiedAmount.subtract(newTotal), "UC-26 request " + request.getModificationRequestId(), actorId)));
        }
    }

    private boolean refundIsStillPending(OrderModificationRequest request) {
        return request.getRefundTransactionId() != null && !payments.findCustomerRefund(request.getRefundTransactionId())
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.REFUND_NOT_FOUND))
                .status().equalsIgnoreCase("VERIFIED");
    }

    private OrderModificationRequest lockReviewable(UUID id) {
        OrderModificationRequest request = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.REQUEST_NOT_FOUND));
        if (request.getRequestStatus() != OrderModificationRequestStatus.PENDING_REVIEW) {
            throw new AppException(OrderModificationErrorCode.INVALID_REQUEST_STATE);
        }
        return request;
    }

    private Order requireEligible(OrderModificationRequest request) {
        Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE));
        boolean dispatched = deliveries.lockByOrderId(order.getOrderId()).stream()
                .map(delivery -> delivery.status() == null ? "" : delivery.status().toUpperCase())
                .anyMatch(status -> List.of("DISPATCHED", "ASSIGNED", "IN_TRANSIT", "RESCHEDULED", "DELIVERED", "FAILED").contains(status));
        boolean eligibleStatus = OrderStatus.PROCESSING.name().equalsIgnoreCase(order.getOrderStatus())
                || OrderStatus.PENDING_CONFIRMATION.name().equalsIgnoreCase(order.getOrderStatus());
        if (dispatched) {
            throw new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE, "Đơn đã xác nhận xuất kho hoặc đang giao hàng nên không thể duyệt yêu cầu đổi hoặc hủy.");
        }
        if (!eligibleStatus) {
            throw ineligibleOrderStatus(order);
        }
        return order;
    }

    private AppException ineligibleOrderStatus(Order order) {
        String status = order.getOrderStatus();
        String label = status == null ? "không xác định" : switch (status.toUpperCase(java.util.Locale.ROOT)) {
            case "DRAFT" -> "nháp";
            case "COMPLETED" -> "đã hoàn tất";
            case "CANCELLED" -> "đã hủy";
            case "PENDING_CANCEL" -> "đang chờ hủy";
            default -> status;
        };
        return new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE,
                "Đơn hàng đang ở trạng thái " + label + ", không thể tạo hoặc duyệt yêu cầu đổi/hủy. Chỉ áp dụng cho đơn chờ xác nhận hoặc đang xử lý, chưa xuất kho.");
    }

    public boolean hasActiveRequest(UUID orderId) {
        return requestRepository.existsByOrderIdAndRequestStatusIn(orderId,
                List.of(OrderModificationRequestStatus.PENDING_REVIEW, OrderModificationRequestStatus.PENDING_CANCEL));
    }

    public boolean hasPendingTerminationRequest(UUID orderId) {
        if (orderId == null) {
            return false;
        }
        return requestRepository.existsByOrderIdAndRequestStatusIn(
                orderId, List.of(OrderModificationRequestStatus.PENDING_CANCEL))
                || requestRepository.existsByOrderIdAndRequestStatusInAndRequestTypeIn(
                        orderId,
                        List.of(OrderModificationRequestStatus.PENDING_REVIEW),
                        List.of(OrderModificationRequestType.FULL_CANCELLATION));
    }

    private void applyPendingConfirmationItemChange(Order order, OrderModificationRequest request) {
        List<OrderModificationRequestItem> requestedItems = requestItemRepository
                .findByModificationRequestIdOrderByCreatedAtAsc(request.getModificationRequestId());
        if (requestedItems.isEmpty()) {
            throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        }
        List<OrderItem> currentItems = orderItemRepository.findByOrderIdForUpdate(order.getOrderId());
        Map<UUID, OrderItem> currentItemsById = currentItems.stream()
                .collect(Collectors.toMap(OrderItem::getOrderItemId, item -> item));
        validateRequestedItems(requestedItems, currentItemsById, order.getOrderId());

        BigDecimal previousTotal = amount(order.getTotalAmount());
        for (OrderModificationRequestItem requested : requestedItems) {
            OrderItem current = currentItemsById.get(requested.getOrderItemId());
            if (current.getComboId() != null || current.getComboGroupId() != null) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            switch (requested.getChangeAction()) {
                case REMOVE -> {
                    current.setQuantity(BigDecimal.ZERO);
                    current.setDiscountAmount(BigDecimal.ZERO);
                    current.setLineTotal(BigDecimal.ZERO);
                }
                case REDUCE -> {
                    BigDecimal quantity = requested.getRequestedQuantity();
                    BigDecimal discount = proportionalDiscount(current.getDiscountAmount(), quantity, current.getQuantity());
                    current.setQuantity(quantity);
                    current.setDiscountAmount(discount);
                    current.setLineTotal(lineTotal(current.getUnitPrice(), quantity, discount));
                }
                case SWAP -> replacePendingOrderItem(current, requested);
            }
        }

        List<OrderItem> updatedItems = orderItemRepository.findByOrderIdForUpdate(order.getOrderId());
        if (updatedItems.stream().noneMatch(item -> amount(item.getQuantity()).signum() > 0)) {
            throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        }
        BigDecimal subtotal = updatedItems.stream()
                .map(item -> amount(item.getLineTotal())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discount = updatedItems.stream()
                .map(item -> amount(item.getDiscountAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = subtotal.add(amount(order.getShippingFee()));
        order.setSubtotal(subtotal);
        order.setDiscountAmount(discount);
        order.setTotalAmount(total);
        if (order.getRemainingDebtAmount() != null || order.getDepositAmount() != null) {
            order.setRemainingDebtAmount(total.subtract(amount(order.getDepositAmount())).max(BigDecimal.ZERO));
        }
        request.setPriceDifference(total.subtract(previousTotal));
    }

    private void replacePendingOrderItem(OrderItem current, OrderModificationRequestItem requested) {
        CatalogSkuSummaryDto replacement = catalogApi.getSkuSummary(requested.getRequestedVariantId())
                .filter(sku -> sku.status() == null || "ACTIVE".equalsIgnoreCase(sku.status()))
                .orElseThrow(() -> new AppException(OrderModificationErrorCode.REPLACEMENT_SKU_NOT_FOUND));
        BigDecimal quantity = current.getQuantity();
        BigDecimal unitPrice = amount(replacement.sellingPrice());
        current.setVariantId(replacement.variantId());
        current.setSku(replacement.sku());
        current.setProductName(replacement.productName() != null
                ? replacement.productName() : replacement.variantName());
        current.setVariantName(replacement.variantName());
        current.setUnitPrice(unitPrice);
        current.setDiscountAmount(BigDecimal.ZERO);
        current.setLineTotal(lineTotal(unitPrice, quantity, BigDecimal.ZERO));
    }

    private BigDecimal proposedTotal(OrderModificationRequest request, BigDecimal currentTotal) {
        if (request.getRequestType() == OrderModificationRequestType.ADDRESS_CHANGE) {
            return amount(currentTotal);
        }
        if (request.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION) {
            return BigDecimal.ZERO;
        }
        List<OrderModificationRequestItem> requestedItems = requestItemRepository
                .findByModificationRequestIdOrderByCreatedAtAsc(request.getModificationRequestId());
        Map<UUID, OrderItem> currentItems = orderItemRepository.findByOrderIdForUpdate(request.getOrderId()).stream()
                .collect(Collectors.toMap(OrderItem::getOrderItemId, item -> item));
        validateRequestedItems(requestedItems, currentItems, request.getOrderId());
        BigDecimal delta = BigDecimal.ZERO;
        for (OrderModificationRequestItem item : requestedItems) {
            OrderItem current = currentItems.get(item.getOrderItemId());
            BigDecimal currentLineTotal = amount(current.getLineTotal());
            if (item.getChangeAction() == OrderModificationItemAction.REMOVE) {
                delta = delta.subtract(currentLineTotal);
            } else if (item.getChangeAction() == OrderModificationItemAction.REDUCE) {
                BigDecimal discount = proportionalDiscount(current.getDiscountAmount(),
                        item.getRequestedQuantity(), current.getQuantity());
                delta = delta.add(lineTotal(current.getUnitPrice(), item.getRequestedQuantity(), discount)
                        .subtract(currentLineTotal));
            } else if (item.getChangeAction() == OrderModificationItemAction.SWAP) {
                CatalogSkuSummaryDto sku = catalogApi.getSkuSummary(item.getRequestedVariantId())
                        .filter(s -> s.status() == null || "ACTIVE".equalsIgnoreCase(s.status()))
                        .orElseThrow(() -> new AppException(OrderModificationErrorCode.REPLACEMENT_SKU_NOT_FOUND));
                if (sku.sellingPrice() == null || sku.sellingPrice().signum() < 0 || sku.sku() == null || sku.sku().isBlank()) {
                    throw new AppException(OrderModificationErrorCode.REPLACEMENT_SKU_NOT_FOUND);
                }
                item.setApprovedUnitPrice(sku.sellingPrice());
                item.setApprovedSku(sku.sku());
                item.setApprovedProductName(sku.productName() != null ? sku.productName() : sku.variantName());
                item.setApprovedVariantName(sku.variantName());
                delta = delta.add(lineTotal(sku.sellingPrice(), current.getQuantity(), BigDecimal.ZERO)
                        .subtract(currentLineTotal));
            }
        }
        return calculateProposedInvoiceTotal(request, currentTotal, requestedItems, delta);
    }

    private BigDecimal calculateProposedInvoiceTotal(OrderModificationRequest request, BigDecimal currentTotal,
            List<OrderModificationRequestItem> changes, BigDecimal fallbackDelta) {
        List<SalesInvoice> all = invoiceRepository.findByOrderIdForUpdate(request.getOrderId()).stream()
                .filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .toList();
        if (all.isEmpty()) {
            Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                    .orElseThrow(() -> new AppException(OrderModificationErrorCode.ORDER_NOT_ELIGIBLE));
            var lines = orderItemRepository.findByOrderIdForUpdate(order.getOrderId());
            BigDecimal subtotal = lines.stream().map(line -> amount(line.getLineTotal())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal lineDiscount = lines.stream().map(line -> amount(line.getDiscountAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal headerDiscount = amount(order.getDiscountAmount()).subtract(lineDiscount).max(BigDecimal.ZERO).min(subtotal);
            BigDecimal base = subtotal.subtract(headerDiscount).max(BigDecimal.ZERO);
            BigDecimal rate = amount(order.getVatRate());
            BigDecimal tax = base.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal shipping = amount(order.getShippingFee());
            if (base.add(tax).add(shipping).compareTo(amount(currentTotal)) != 0) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            BigDecimal updatedSubtotal = subtotal.add(fallbackDelta).max(BigDecimal.ZERO);
            BigDecimal updatedDiscount = subtotal.signum() > 0 && updatedSubtotal.compareTo(subtotal) < 0
                    ? proportionalDiscount(headerDiscount, updatedSubtotal, subtotal) : headerDiscount;
            BigDecimal updatedBase = updatedSubtotal.subtract(updatedDiscount).max(BigDecimal.ZERO);
            BigDecimal updatedTax = updatedBase.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            return updatedBase.add(updatedTax).add(shipping);
        }
        if (all.stream().anyMatch(invoice -> "ADJUSTMENT".equalsIgnoreCase(invoice.getInvoiceType()))) {
            throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE, "Đơn đã có hóa đơn điều chỉnh còn hiệu lực. Chưa thể tính tự động thay đổi tiếp theo; vui lòng kiểm tra hóa đơn trước khi duyệt.");
        }
        var replaced = all.stream().filter(invoice -> "REPLACEMENT".equalsIgnoreCase(invoice.getInvoiceType()))
                .map(SalesInvoice::getOriginalInvoiceId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        var invoices = all.stream().filter(invoice -> !replaced.contains(invoice.getInvoiceId())).toList();
        var invoiceIds = invoices.stream().map(SalesInvoice::getInvoiceId).toList();
        if (invoiceIds.isEmpty()) throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        var persisted = invoiceItemRepository.findByInvoiceIdInForUpdate(invoiceIds);
        if (persisted.isEmpty()) throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        List<SalesInvoiceItem> copies = persisted.stream().map(item -> SalesInvoiceItem.builder()
                .invoiceItemId(item.getInvoiceItemId()).invoiceId(item.getInvoiceId()).orderItemId(item.getOrderItemId())
                .variantId(item.getVariantId()).quantity(item.getQuantity()).unitPrice(item.getUnitPrice())
                .discountAmount(item.getDiscountAmount()).taxRate(item.getTaxRate()).lineTotal(item.getLineTotal()).build()).toList();
        var changedInvoiceIds = new HashSet<UUID>();
        for (var change : changes) {
            var affected = copies.stream().filter(item -> change.getOrderItemId().equals(item.getOrderItemId()))
                    .sorted(Comparator.comparing(SalesInvoiceItem::getInvoiceId).reversed()).toList();
            if (affected.isEmpty() || affected.stream().map(item -> amount(item.getQuantity()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(change.getOriginalQuantity()) != 0) {
                throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
            }
            BigDecimal remaining = change.getChangeAction() == OrderModificationItemAction.REMOVE
                    ? change.getOriginalQuantity()
                    : change.getChangeAction() == OrderModificationItemAction.REDUCE
                        ? change.getOriginalQuantity().subtract(change.getRequestedQuantity()) : BigDecimal.ZERO;
            for (var item : affected) {
                if (change.getChangeAction() == OrderModificationItemAction.SWAP) {
                    item.setUnitPrice(change.getApprovedUnitPrice());
                    item.setDiscountAmount(BigDecimal.ZERO);
                    item.setLineTotal(lineTotal(item.getUnitPrice(), item.getQuantity(), BigDecimal.ZERO));
                    changedInvoiceIds.add(item.getInvoiceId());
                } else if (remaining.signum() > 0) {
                    BigDecimal removed = item.getQuantity().min(remaining);
                    BigDecimal retained = item.getQuantity().subtract(removed);
                    BigDecimal lineDiscount = proportionalDiscount(item.getDiscountAmount(), retained, item.getQuantity());
                    item.setQuantity(retained);
                    item.setDiscountAmount(lineDiscount);
                    item.setLineTotal(lineTotal(item.getUnitPrice(), retained, lineDiscount));
                    remaining = remaining.subtract(removed);
                    changedInvoiceIds.add(item.getInvoiceId());
                }
            }
            if (remaining.signum() != 0) throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        }
        BigDecimal delta = BigDecimal.ZERO;
        for (var invoice : invoices) {
            if (!changedInvoiceIds.contains(invoice.getInvoiceId())) continue;
            var lines = copies.stream().filter(item -> invoice.getInvoiceId().equals(item.getInvoiceId())).toList();
            BigDecimal subtotal = lines.stream().map(item -> amount(item.getLineTotal())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal originalSubtotal = amount(invoice.getSubtotal());
            BigDecimal discount = originalSubtotal.signum() > 0 && subtotal.compareTo(originalSubtotal) < 0
                    ? proportionalDiscount(invoice.getDiscountAmount(), subtotal, originalSubtotal)
                    : amount(invoice.getDiscountAmount());
            discount = discount.min(subtotal).max(BigDecimal.ZERO);
            BigDecimal total = subtotal.subtract(discount).add(calculateInvoiceTax(lines, subtotal, discount));
            delta = delta.add(total.subtract(amount(invoice.getTotalAmount())));
        }
        return amount(currentTotal).add(delta).max(BigDecimal.ZERO);
    }

    private OrderModificationRequest find(UUID id) {
        return requestRepository.findById(id).orElseThrow(() -> new AppException(OrderModificationErrorCode.REQUEST_NOT_FOUND));
    }

    private boolean hasTaxInvoiceLink(SalesInvoice invoice) {
        return invoice.getProviderInvoiceId() != null && !invoice.getProviderInvoiceId().isBlank()
                && invoice.getSignedAt() != null;
    }

    private boolean hasIssuedInternalInvoice(List<SalesInvoice> invoices) {
        return invoices.stream().anyMatch(invoice -> SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(invoice.getStatus()));
    }

    private void validateInternalInvoiceOperation(Order order, List<SalesInvoice> invoices) {
        boolean unsafe = invoices.stream()
                .filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .anyMatch(invoice -> (invoice.getProviderInvoiceId() != null && !invoice.getProviderInvoiceId().isBlank())
                        || (invoice.getProviderCode() != null && !invoice.getProviderCode().isBlank())
                        || invoice.getSignedAt() != null
                        || "ADJUSTMENT".equalsIgnoreCase(invoice.getInvoiceType())
                        || "REPLACEMENT".equalsIgnoreCase(invoice.getInvoiceType())
                        || (!SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(invoice.getStatus())
                            && !SalesInvoiceStatus.DRAFT.name().equalsIgnoreCase(invoice.getStatus())));
        if (unsafe) throw new AppException(OrderModificationErrorCode.INTERNAL_INVOICE_UNSAFE);
        List<UUID> activeInvoiceIds = invoices.stream()
                .filter(invoice -> !SalesInvoiceStatus.CANCELLED.name().equalsIgnoreCase(invoice.getStatus()))
                .map(SalesInvoice::getInvoiceId).toList();
        Set<UUID> invoicesWithLines = invoiceItemRepository.findByInvoiceIdInForUpdate(activeInvoiceIds).stream()
                .map(SalesInvoiceItem::getInvoiceId).collect(Collectors.toSet());
        if (!invoicesWithLines.containsAll(activeInvoiceIds)) {
            throw new AppException(OrderModificationErrorCode.INTERNAL_INVOICE_UNSAFE,
                    "Hóa đơn còn hiệu lực thiếu dòng hàng. Vui lòng kiểm tra dữ liệu trước khi duyệt.");
        }
        if (paymentAllocations.hasActiveAllocationsForInvoices(activeInvoiceIds)) {
            throw new AppException(OrderModificationErrorCode.INTERNAL_INVOICE_UNSAFE,
                    "Hóa đơn chưa liên kết HĐĐT có phân bổ tiền đang hiệu lực. Vui lòng đối soát dữ liệu trước khi duyệt.");
        }
        boolean draftDelivery = deliveries.lockByOrderId(order.getOrderId()).stream()
                .anyMatch(delivery -> delivery.status() == null || !"CANCELLED".equalsIgnoreCase(delivery.status()));
        if (draftDelivery) throw new AppException(OrderModificationErrorCode.DELIVERY_DRAFT_BLOCKS_INTERNAL_INVOICE);
    }

    private void completeInternalInvoiceChange(Order order, OrderModificationRequest request, UUID actorId,
            List<SalesInvoice> invoices) {
        validateInternalInvoiceOperation(order, invoices);
        OffsetDateTime now = OffsetDateTime.now();
        List<SalesInvoice> effective = new ArrayList<>(invoices);
        Map<UUID, UUID> originalIds = new java.util.HashMap<>();
        List<SalesInvoice> issued = invoices.stream()
                .filter(invoice -> SalesInvoiceStatus.ISSUED.name().equalsIgnoreCase(invoice.getStatus())).toList();
        if (request.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION) {
            for (SalesInvoice invoice : issued) markInternalInvoiceCancelled(invoice, request, actorId, now);
            cancelOrder(order, request, actorId);
            return;
        }
        List<UUID> sourceIds = issued.stream().map(SalesInvoice::getInvoiceId).toList();
        Map<UUID, List<SalesInvoiceItem>> items = invoiceItemRepository.findByInvoiceIdInForUpdate(sourceIds).stream()
                .collect(Collectors.groupingBy(SalesInvoiceItem::getInvoiceId));
        for (SalesInvoice source : issued) {
            List<SalesInvoiceItem> sourceItems = items.getOrDefault(source.getInvoiceId(), List.of());
            if (sourceItems.isEmpty()) throw new AppException(OrderModificationErrorCode.INTERNAL_INVOICE_UNSAFE);
            UUID newId = UUID.randomUUID();
            SalesInvoice replacement = SalesInvoice.builder().invoiceId(newId)
                    .invoiceCode("INT-" + newId.toString().toUpperCase(java.util.Locale.ROOT))
                    .orderId(source.getOrderId()).customerId(source.getCustomerId())
                    .invoiceType("INTERNAL_REPLACEMENT").originalInvoiceId(source.getInvoiceId())
                    .issueDate(now).createdAt(now).createdBy(actorId).issuedAt(now).issuedBy(actorId)
                    .batchNo(source.getBatchNo()).batchName(source.getBatchName())
                    .scheduledDeliveryDate(source.getScheduledDeliveryDate())
                    .creditTermDays(source.getCreditTermDays()).dueDate(source.getDueDate())
                    .status(SalesInvoiceStatus.ISSUED.name()).subtotal(source.getSubtotal())
                    .discountAmount(source.getDiscountAmount()).taxAmount(source.getTaxAmount())
                    .totalAmount(source.getTotalAmount())
                    .note("Thay thế nội bộ hóa đơn " + source.getInvoiceCode() + " theo yêu cầu " + request.getModificationRequestId())
                    .build();
            replacement = invoiceRepository.saveAndFlush(replacement);
            for (SalesInvoiceItem item : sourceItems) {
                invoiceItemRepository.save(SalesInvoiceItem.builder().invoiceItemId(UUID.randomUUID())
                        .invoiceId(newId).orderItemId(item.getOrderItemId()).variantId(item.getVariantId())
                        .description(item.getDescription()).quantity(item.getQuantity()).unitPrice(item.getUnitPrice())
                        .discountAmount(item.getDiscountAmount()).taxRate(item.getTaxRate()).lineTotal(item.getLineTotal()).build());
            }
            markInternalInvoiceCancelled(source, request, actorId, now);
            originalIds.put(newId, source.getInvoiceId());
            effective.add(replacement);
        }
        invoiceItemRepository.flush();
        applyStoreOnlyItemChange(order, request, actorId, effective, originalIds);
        if (amount(order.getTotalAmount()).compareTo(amount(request.getApprovedOrderTotal())) != 0) {
            throw new AppException(OrderModificationErrorCode.INVALID_ITEM_CHANGE);
        }
        BigDecimal verified = amount(payments.getVerifiedPaymentSummary(order.getOrderId()).verifiedAmount());
        order.setPaymentStatus(verified.signum() <= 0 ? PaymentStatus.UNPAID.name()
                : verified.compareTo(amount(order.getTotalAmount())) >= 0
                    ? PaymentStatus.PAID.name() : PaymentStatus.PARTIALLY_PAID.name());
        request.setPriceDifference(amount(order.getTotalAmount()).subtract(verified));
    }

    private void markInternalInvoiceCancelled(SalesInvoice invoice, OrderModificationRequest request, UUID actorId,
            OffsetDateTime now) {
        invoice.setStatus(SalesInvoiceStatus.CANCELLED.name());
        invoice.setCancelledBy(actorId);
        invoice.setCancelledAt(now);
        String suffix = "UC-26 " + request.getModificationRequestId();
        invoice.setNote(invoice.getNote() == null ? suffix : invoice.getNote() + "\n" + suffix);
    }

    private void cancelOrder(Order order, OrderModificationRequest request, UUID actorId) {
        for (StockReservationService.Reservation reservation : reservations.findByOrder(order.getOrderId())) {
            if (reservation.heldQty().signum() > 0) {
                reservations.release(new StockReservationService.Release(
                        deterministicId(request, "cancel", reservation.reservationId()), reservation.reservationId(),
                        reservation.heldQty(), "Approved UC-26 cancellation " + request.getModificationRequestId(), actorId));
            }
        }
        for (SalesInvoice invoice : invoiceRepository.findByOrderIdForUpdate(order.getOrderId())) {
            if (SalesInvoiceStatus.DRAFT.name().equalsIgnoreCase(invoice.getStatus())) {
                invoice.setStatus(SalesInvoiceStatus.CANCELLED.name());
                invoice.setCancelledBy(actorId);
                invoice.setCancelledAt(OffsetDateTime.now());
            }
        }
        order.setOrderStatus(OrderStatus.CANCELLED.name());
    }

    private OrderModificationRequestResponse toResponse(OrderModificationRequest request) {
        OrderModificationRequestResponse response = mapper.toResponse(request);
        response.setItems(mapper.toItemResponses(requestItemRepository
                .findByModificationRequestIdOrderByCreatedAtAsc(request.getModificationRequestId())));
        return response;
    }

    private OrderModificationRequestResponse toResponseWithItems(OrderModificationRequest request,
                                                                  List<OrderModificationRequestItem> items) {
        OrderModificationRequestResponse response = mapper.toResponse(request);
        response.setItems(mapper.toItemResponses(items));
        return response;
    }

    private void audit(UUID actorId, OrderModificationRequest request, String action,
                       OrderModificationRequestStatus oldStatus, OrderModificationRequestStatus newStatus, String reason) {
        events.publishEvent(new OrderModificationRequestReviewedEvent(
                UUID.randomUUID(), actorId, request.getModificationRequestId(), request.getOrderId(), action,
                Map.of("status", oldStatus.name()),
                Map.of("status", newStatus.name(), "requestType", request.getRequestType().name()), reason, Instant.now()));
    }

    private static OrderModificationRequestType parseRequestType(String value) {
        try {
            return OrderModificationRequestType.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new AppException(OrderModificationErrorCode.INVALID_REQUESTED_ITEM);
        }
    }

    private static OrderModificationItemAction parseItemAction(String value) {
        try {
            return OrderModificationItemAction.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new AppException(OrderModificationErrorCode.INVALID_REQUESTED_ITEM);
        }
    }

    private static UUID deterministicId(OrderModificationRequest request, String operation, UUID resourceId) {
        return UUID.nameUUIDFromBytes(("uc26:" + request.getModificationRequestId() + ":" + operation + ":" + resourceId)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static BigDecimal proportionalDiscount(BigDecimal discount, BigDecimal retained, BigDecimal original) {
        return original == null || original.signum() == 0 ? BigDecimal.ZERO
                : amount(discount).multiply(retained).divide(original, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal lineTotal(BigDecimal unitPrice, BigDecimal quantity, BigDecimal discount) {
        return amount(unitPrice).multiply(amount(quantity)).subtract(amount(discount)).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static String description(OrderItem line) {
        if (line.getProductName() == null) {
            return line.getVariantName();
        }
        return line.getVariantName() == null || line.getVariantName().isBlank()
                ? line.getProductName() : line.getProductName() + " - " + line.getVariantName();
    }

    private static BigDecimal amount(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
