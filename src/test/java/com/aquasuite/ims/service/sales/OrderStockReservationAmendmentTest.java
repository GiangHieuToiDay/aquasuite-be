package com.aquasuite.ims.service.sales;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.finance.command.CreditAuthorizationCommand;
import com.aquasuite.ims.dto.finance.response.CreditAuthorizationDecision;
import com.aquasuite.ims.dto.finance.response.OrderReceivableView;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.sales.request.UpdateSalesInvoiceRequest;
import com.aquasuite.ims.dto.sales.response.OrderStockReservationView;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.inventory.ReservationErrorCode;
import com.aquasuite.ims.exception.sales.ProjectDepositErrorCode;
import com.aquasuite.ims.exception.sales.SalesErrorCode;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.StockReservationRepository;
import com.aquasuite.ims.repository.sales.OrderItemRepository;
import com.aquasuite.ims.repository.sales.OrderModificationRequestRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceItemRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.repository.sales.ReservationRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.crm.CustomerService;
import com.aquasuite.ims.service.finance.CreditControlService;
import com.aquasuite.ims.service.finance.PaymentService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.repository.sales.OrderModificationRequestItemRepository;
import com.aquasuite.ims.service.inventory.StockReservationService;
import com.aquasuite.ims.service.inventory.impl.StockReservationServiceImpl;
import com.aquasuite.ims.service.sales.OrderReservationService;
import com.aquasuite.ims.service.sales.helper.ReservationActorNames;
import com.aquasuite.ims.service.sales.impl.OrderReservationServiceImpl;
import com.aquasuite.ims.service.sales.impl.SalesInvoiceServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderStockReservationAmendmentTest {

    private final OrderModificationRequestRepository decisions = mock(OrderModificationRequestRepository.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderItemRepository items = mock(OrderItemRepository.class);
    private final ReservationRepository reservationStore = mock(ReservationRepository.class);
    private final PaymentService finance = mock(PaymentService.class);
    private final StockReservationService inventoryReservation = mock(StockReservationService.class);
    private final IamQueryService iam = mock(IamQueryService.class);
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    private OrderReservationServiceImpl service;

    private UUID orderId;
    private UUID item1Id;
    private UUID item2Id;
    private UUID variant1Id;
    private UUID variant2Id;
    private UUID customerId;
    private UUID actorId;

    @BeforeEach
    void setUp() {
        service = new OrderReservationServiceImpl(
                orders, items, reservationStore, finance, inventoryReservation, iam, json,
                decisions,
                mock(OrderModificationRequestItemRepository.class),
                new ReservationActorNames(iam));
        orderId = UUID.randomUUID();
        item1Id = UUID.randomUUID();
        item2Id = UUID.randomUUID();
        variant1Id = UUID.randomUUID();
        variant2Id = UUID.randomUUID();
        customerId = UUID.randomUUID();
        actorId = UUID.randomUUID();
        when(iam.getCurrentUser()).thenReturn(UserSummaryDto.builder().id(actorId).roles(List.of("SHOP_OWNER")).build());
    }

    @Test
    void getDoesNotThrowOnPricingDriftAndFlagsScopeChangedWhenNoUc36Review() throws Exception {
        Order order = Order.builder()
                .orderId(orderId).customerId(customerId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("120")).depositAmount(new BigDecimal("24")).reserveStockAfterDeposit(true)
                .build();
        OrderItem currentItem = OrderItem.builder()
                .orderItemId(item1Id).orderId(orderId).variantId(variant1Id)
                .quantity(new BigDecimal("6")).lineTotal(new BigDecimal("120")).build();
        String stalePricing = json.writeValueAsString(List.of(new BigDecimal("40"),
                List.of(List.of(item1Id, variant1Id, new BigDecimal("4"), new BigDecimal("40")))));
        String staleLines = json.writeValueAsString(List.of(MapLine.of(item1Id, new BigDecimal("4"))));

        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(items.findByOrderId(orderId)).thenReturn(List.of(currentItem));
        var selected = selection(staleLines, stalePricing, new BigDecimal("40"), "WH_MAIN", actorId);
        when(reservationStore.selection(orderId)).thenReturn(Optional.of(selected));
        when(decisions.existsByOrderIdAndRequestStatusInAndRequestTypeIn(eq(orderId), any(), any())).thenReturn(false);
        when(reservationStore.latestAllocation(orderId)).thenReturn(Optional.empty());
        when(inventoryReservation.findByOrder(orderId)).thenReturn(List.of());
        when(finance.getOrderReceivable(orderId)).thenReturn(Optional.of(
                new OrderReceivableView(orderId, new BigDecimal("120"), new BigDecimal("24"), BigDecimal.ZERO,
                        new BigDecimal("96"), "PARTIALLY_PAID", new BigDecimal("24"), true)));

        OrderStockReservationView view = service.get(orderId);
        assertThat(view.scopeChanged()).isTrue();
        assertThat(view.payment().depositSatisfied()).isTrue();

        when(decisions.existsByOrderIdAndRequestStatusInAndRequestTypeIn(eq(orderId), any(), any())).thenReturn(true);
        OrderStockReservationView uc36View = service.get(orderId);
        assertThat(uc36View.scopeChanged()).isFalse();
    }

    @Test
    void synchronizeAmendedOrderSyncsExistingHoldsUpdatesSelectionAndAllocatesWhenDepositSatisfied() throws Exception {
        Order order = Order.builder()
                .orderId(orderId).customerId(customerId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("120")).depositAmount(new BigDecimal("24")).reserveStockAfterDeposit(true)
                .build();
        OrderItem item1 = OrderItem.builder()
                .orderItemId(item1Id).orderId(orderId).variantId(variant1Id)
                .quantity(new BigDecimal("6")).lineTotal(new BigDecimal("60")).build();
        OrderItem item2 = OrderItem.builder()
                .orderItemId(item2Id).orderId(orderId).variantId(variant2Id)
                .quantity(new BigDecimal("3")).lineTotal(new BigDecimal("60")).build();
        UUID deletedItemId = UUID.randomUUID();
        UUID deletedVariantId = UUID.randomUUID();

        String stalePricing = json.writeValueAsString(List.of(new BigDecimal("40"),
                List.of(List.of(item1Id, variant1Id, new BigDecimal("4"), new BigDecimal("40")))));
        String staleLines = json.writeValueAsString(List.of(MapLine.of(item1Id, new BigDecimal("4"))));

        when(items.findByOrderId(orderId)).thenReturn(List.of(item1, item2));
        var selected = selection(staleLines, stalePricing, new BigDecimal("40"), "WH_MAIN", actorId);
        when(reservationStore.selection(orderId)).thenReturn(Optional.of(selected));
        when(decisions.existsByOrderIdAndRequestStatusInAndRequestTypeIn(eq(orderId), any(), any())).thenReturn(false);
        when(inventoryReservation.findByOrder(orderId)).thenReturn(List.of(
                new StockReservationService.Reservation(UUID.randomUUID(), orderId, item1Id, variant1Id, "WH_MAIN",
                        new BigDecimal("4"), new BigDecimal("4"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                new StockReservationService.Reservation(UUID.randomUUID(), orderId, deletedItemId, deletedVariantId, "WH_MAIN",
                        new BigDecimal("2"), new BigDecimal("2"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
        ));
        when(finance.getOrderReceivable(orderId)).thenReturn(Optional.of(
                new OrderReceivableView(orderId, new BigDecimal("120"), new BigDecimal("24"), BigDecimal.ZERO,
                        new BigDecimal("96"), "PARTIALLY_PAID", new BigDecimal("24"), true)));

        service.synchronizeAmendedOrder(order, actorId);

        verify(inventoryReservation).syncOrderLineTarget(any(), eq(orderId), eq(item1Id), eq(variant1Id),
                eq(new BigDecimal("6")), any(), eq(actorId));
        verify(inventoryReservation).syncOrderLineTarget(any(), eq(orderId), eq(deletedItemId), eq(deletedVariantId),
                eq(BigDecimal.ZERO), any(), eq(actorId));
        verify(reservationStore).updateSelection(eq(orderId), any(), any(), eq(new BigDecimal("120.00")), eq(actorId));
        verify(reservationStore).clearFailures(orderId);
        verify(inventoryReservation).reserveDeferredDeposit(argThat(cmd ->
                cmd.orderItemId().equals(item1Id) && cmd.requestedQty().compareTo(new BigDecimal("6")) == 0));
        verify(inventoryReservation).reserveDeferredDeposit(argThat(cmd ->
                cmd.orderItemId().equals(item2Id) && cmd.requestedQty().compareTo(new BigDecimal("3")) == 0));
    }

    @Test
    void synchronizeAmendedOrderWaitsForAdditionalDepositWhenNotSatisfiedAndNeverOverridesUc36() throws Exception {
        Order order = Order.builder()
                .orderId(orderId).customerId(customerId).orderStatus("PROCESSING")
                .totalAmount(new BigDecimal("120")).depositAmount(new BigDecimal("24")).reserveStockAfterDeposit(true)
                .build();
        OrderItem item1 = OrderItem.builder()
                .orderItemId(item1Id).orderId(orderId).variantId(variant1Id)
                .quantity(new BigDecimal("6")).lineTotal(new BigDecimal("120")).build();
        when(items.findByOrderId(orderId)).thenReturn(List.of(item1));
        var selected = selection("[]", "[]", new BigDecimal("40"), "WH_MAIN", actorId);
        when(reservationStore.selection(orderId)).thenReturn(Optional.of(selected));
        when(decisions.existsByOrderIdAndRequestStatusInAndRequestTypeIn(eq(orderId), any(), any())).thenReturn(false);
        when(finance.getOrderReceivable(orderId)).thenReturn(Optional.of(
                new OrderReceivableView(orderId, new BigDecimal("120"), new BigDecimal("8"), BigDecimal.ZERO,
                        new BigDecimal("112"), "PARTIALLY_PAID", new BigDecimal("24"), false)));

        service.synchronizeAmendedOrder(order, actorId);

        verify(reservationStore).updateSelection(eq(orderId), any(), any(), eq(new BigDecimal("120.00")), eq(actorId));
        verify(inventoryReservation, never()).reserveDeferredDeposit(any());

        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(decisions.existsByOrderIdAndRequestStatusInAndRequestTypeIn(eq(orderId), any(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.reconcile(orderId))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ProjectDepositErrorCode.RESERVATION_SELECTION_CONFLICT);
    }

    @Test
    void stockReservationSyncOrderLineTargetReleasesExcessUpdatesTargetAndRejectsBelowConsumed() {
        InventoryRepository invRepo = mock(InventoryRepository.class);
        StockReservationRepository stockStore = mock(StockReservationRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        StockReservationServiceImpl stockService = new StockReservationServiceImpl(invRepo, stockStore, json, events);

        UUID reservationId = UUID.randomUUID();
        UUID inventoryId = UUID.randomUUID();
        Inventory inv = Inventory.builder()
                .inventoryId(inventoryId).variantId(variant1Id).warehouseCode("WH_MAIN")
                .onHandQty(new BigDecimal("10")).reservedQty(new BigDecimal("6")).build();
        StockReservationService.Reservation currentRow = new StockReservationService.Reservation(
                reservationId, orderId, item1Id, variant1Id, "WH_MAIN",
                new BigDecimal("6"), new BigDecimal("6"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        StockReservationService.Reservation afterRelease = new StockReservationService.Reservation(
                reservationId, orderId, item1Id, variant1Id, "WH_MAIN",
                new BigDecimal("6"), new BigDecimal("2"), BigDecimal.ZERO, new BigDecimal("4"), BigDecimal.ZERO);

        var current = row(currentRow);
        var refreshed = row(afterRelease);
        when(stockStore.line(orderId, item1Id)).thenReturn(List.of(current), List.of(refreshed));
        when(stockStore.reservation(reservationId)).thenReturn(Optional.of(current));
        when(invRepo.findByVariantIdAndWarehouseCodeForUpdate(variant1Id, "WH_MAIN")).thenReturn(Optional.of(inv));

        stockService.syncOrderLineTarget(UUID.randomUUID(), orderId, item1Id, variant1Id,
                new BigDecimal("2"), "Draft invoice reduced", actorId);

        assertThat(inv.getReservedQty()).isEqualByComparingTo("2");
        verify(stockStore).updateRequestedQty(orderId, item1Id, new BigDecimal("6"));

        StockReservationService.Reservation consumedRow = new StockReservationService.Reservation(
                reservationId, orderId, item1Id, variant1Id, "WH_MAIN",
                new BigDecimal("5"), new BigDecimal("1"), new BigDecimal("3"), BigDecimal.ZERO, new BigDecimal("1"));
        var consumed = row(consumedRow);
        when(stockStore.line(orderId, item1Id)).thenReturn(List.of(consumed));
        assertThatThrownBy(() -> stockService.syncOrderLineTarget(UUID.randomUUID(), orderId, item1Id, variant1Id,
                new BigDecimal("2"), "Below consumed", actorId))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ReservationErrorCode.CONFLICT);
    }

    @Test
    void salesInvoiceUpdateDraftTriggersUc29SynchronizationAndSkipsLegacyInventoryHolds() {
        SalesInvoiceRepository invRepo = mock(SalesInvoiceRepository.class);
        SalesInvoiceItemRepository invItemRepo = mock(SalesInvoiceItemRepository.class);
        OrderModificationRequestRepository modRepo = mock(OrderModificationRequestRepository.class);
        CatalogLookupService catalog = mock(CatalogLookupService.class);
        InventoryService legacyInventory = mock(InventoryService.class);
        CreditControlService credit = mock(CreditControlService.class);
        CustomerService crm = mock(CustomerService.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        OrderReservationService uc29 = mock(OrderReservationService.class);

        SalesInvoiceServiceImpl invoiceService = new SalesInvoiceServiceImpl(
                invRepo, invItemRepo, orders, items, modRepo, catalog, legacyInventory, finance,
                credit, crm, iam, events, uc29);

        UUID invoiceId = UUID.randomUUID();
        Order order = Order.builder()
                .orderId(orderId).orderCode("DH-TEST").customerId(customerId).salesStaffId(actorId)
                .orderType("PROJECT").orderStatus("PROCESSING").depositPercent(new BigDecimal("20"))
                .depositAmount(new BigDecimal("20")).totalAmount(new BigDecimal("100"))
                .reserveStockAfterDeposit(true).build();
        SalesInvoice invoice = SalesInvoice.builder()
                .invoiceId(invoiceId).invoiceCode("INV-1").orderId(orderId).customerId(customerId)
                .invoiceType("PROJECT").batchNo(1).status("DRAFT").issueDate(OffsetDateTime.now()).build();
        OrderItem existingItem = OrderItem.builder()
                .orderItemId(item1Id).orderId(orderId).variantId(variant1Id).sku("SKU-1")
                .productName("Prod 1").variantName("Var 1").quantity(new BigDecimal("4"))
                .unitPrice(new BigDecimal("10")).discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("40")).build();
        SalesInvoiceItem existingInvItem = SalesInvoiceItem.builder()
                .invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId).orderItemId(item1Id).variantId(variant1Id)
                .quantity(new BigDecimal("4")).unitPrice(new BigDecimal("10")).discountAmount(BigDecimal.ZERO)
                .taxRate(BigDecimal.ZERO).lineTotal(new BigDecimal("40")).build();

        when(invRepo.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(invRepo.findById(invoiceId)).thenReturn(Optional.of(invoice));
        when(orders.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(modRepo.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(invItemRepo.findByInvoiceIdOrderByInvoiceItemIdAsc(invoiceId)).thenReturn(List.of(existingInvItem));
        when(invRepo.findByOrderIdOrderByBatchNoAscCreatedAtAsc(orderId)).thenReturn(List.of(invoice));
        when(items.findByOrderId(orderId)).thenReturn(List.of(existingItem));
        when(items.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(invRepo.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(orders.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(catalog.getSkuSummary(variant1Id)).thenReturn(Optional.of(
                CatalogSkuSummaryDto.builder().variantId(variant1Id).sku("SKU-1").sellingPrice(new BigDecimal("10")).status("ACTIVE").build()));
        when(legacyInventory.checkAvailability(variant1Id, new BigDecimal("2"))).thenReturn(true);
        when(iam.getCurrentUserId()).thenReturn(actorId);
        when(finance.getOrderReceivable(orderId)).thenReturn(Optional.of(
                new OrderReceivableView(orderId, new BigDecimal("60"), new BigDecimal("8"), BigDecimal.ZERO,
                        new BigDecimal("52"), "PARTIALLY_PAID", new BigDecimal("12"), false)));

        UpdateSalesInvoiceRequest req = new UpdateSalesInvoiceRequest();
        UpdateSalesInvoiceRequest.UpdateInvoiceItemInput line = new UpdateSalesInvoiceRequest.UpdateInvoiceItemInput();
        line.setVariantId(variant1Id);
        line.setQuantity(new BigDecimal("6"));
        line.setDiscountAmount(BigDecimal.ZERO);
        req.setItems(List.of(line));

        invoiceService.updateDraftInvoice(invoiceId, req);

        verify(legacyInventory, never()).reserveStock(any(), any());
        verify(uc29).synchronizeAmendedOrder(order, actorId);
        assertThat(order.getDepositAmount()).isEqualByComparingTo("12.00");
    }

    @Test
    void salesInvoiceUpdateDraftRejectsCreditLimitIncreaseOnCreditOrder() {
        SalesInvoiceRepository invRepo = mock(SalesInvoiceRepository.class);
        SalesInvoiceItemRepository invItemRepo = mock(SalesInvoiceItemRepository.class);
        OrderModificationRequestRepository modRepo = mock(OrderModificationRequestRepository.class);
        CatalogLookupService catalog = mock(CatalogLookupService.class);
        InventoryService legacyInventory = mock(InventoryService.class);
        CreditControlService credit = mock(CreditControlService.class);
        CustomerService crm = mock(CustomerService.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        OrderReservationService uc29 = mock(OrderReservationService.class);

        SalesInvoiceServiceImpl invoiceService = new SalesInvoiceServiceImpl(
                invRepo, invItemRepo, orders, items, modRepo, catalog, legacyInventory, finance,
                credit, crm, iam, events, uc29);

        UUID invoiceId = UUID.randomUUID();
        Order order = Order.builder()
                .orderId(orderId).orderCode("DH-CREDIT").customerId(customerId).salesStaffId(actorId)
                .orderType("RETAIL").orderChannel("COUNTER").orderStatus("PROCESSING")
                .paymentMethod("CREDIT").totalAmount(new BigDecimal("40")).build();
        SalesInvoice invoice = SalesInvoice.builder()
                .invoiceId(invoiceId).invoiceCode("INV-1").orderId(orderId).customerId(customerId)
                .invoiceType("STORE").batchNo(1).status("DRAFT").issueDate(OffsetDateTime.now()).build();
        OrderItem existingItem = OrderItem.builder()
                .orderItemId(item1Id).orderId(orderId).variantId(variant1Id).sku("SKU-1")
                .productName("Prod 1").variantName("Var 1").quantity(new BigDecimal("4"))
                .unitPrice(new BigDecimal("10")).discountAmount(BigDecimal.ZERO).lineTotal(new BigDecimal("40")).build();
        SalesInvoiceItem existingInvItem = SalesInvoiceItem.builder()
                .invoiceItemId(UUID.randomUUID()).invoiceId(invoiceId).orderItemId(item1Id).variantId(variant1Id)
                .quantity(new BigDecimal("4")).unitPrice(new BigDecimal("10")).discountAmount(BigDecimal.ZERO)
                .taxRate(BigDecimal.ZERO).lineTotal(new BigDecimal("40")).build();

        when(invRepo.findByInvoiceIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(orders.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(modRepo.existsByOrderIdAndRequestStatusIn(eq(orderId), any())).thenReturn(false);
        when(invItemRepo.findByInvoiceIdOrderByInvoiceItemIdAsc(invoiceId)).thenReturn(List.of(existingInvItem));
        when(invRepo.findByOrderIdOrderByBatchNoAscCreatedAtAsc(orderId)).thenReturn(List.of(invoice));
        when(items.findByOrderId(orderId)).thenReturn(List.of(existingItem));
        when(items.findById(item1Id)).thenReturn(Optional.of(existingItem));
        when(items.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(invRepo.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(catalog.getSkuSummary(variant1Id)).thenReturn(Optional.of(
                CatalogSkuSummaryDto.builder().variantId(variant1Id).sku("SKU-1").sellingPrice(new BigDecimal("10")).status("ACTIVE").build()));
        when(legacyInventory.checkAvailability(variant1Id, new BigDecimal("2"))).thenReturn(true);
        when(iam.getCurrentUserId()).thenReturn(actorId);
        when(finance.getOrderReceivable(orderId)).thenReturn(Optional.of(
                new OrderReceivableView(orderId, new BigDecimal("60"), BigDecimal.ZERO, BigDecimal.ZERO,
                        new BigDecimal("60"), "UNPAID", BigDecimal.ZERO, false)));
        when(credit.authorize(new CreditAuthorizationCommand(customerId, orderId, "COUNTER", new BigDecimal("20.00"))))
                .thenReturn(new CreditAuthorizationDecision(false, "CREDIT_LIMIT_EXCEEDED", new BigDecimal("10.00")));

        UpdateSalesInvoiceRequest req = new UpdateSalesInvoiceRequest();
        UpdateSalesInvoiceRequest.UpdateInvoiceItemInput line = new UpdateSalesInvoiceRequest.UpdateInvoiceItemInput();
        line.setVariantId(variant1Id);
        line.setQuantity(new BigDecimal("6"));
        line.setDiscountAmount(BigDecimal.ZERO);
        req.setItems(List.of(line));

        assertThatThrownBy(() -> invoiceService.updateDraftInvoice(invoiceId, req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(SalesErrorCode.CREDIT_LIMIT_EXCEEDED);
    }

    private StockReservationRepository.ReservationRow row(StockReservationService.Reservation reservation) {
        var row = mock(StockReservationRepository.ReservationRow.class);
        when(row.getReservationId()).thenReturn(reservation.reservationId());
        when(row.getOrderId()).thenReturn(reservation.orderId());
        when(row.getOrderItemId()).thenReturn(reservation.orderItemId());
        when(row.getVariantId()).thenReturn(reservation.variantId());
        when(row.getWarehouseCode()).thenReturn(reservation.warehouseCode());
        when(row.getRequestedQty()).thenReturn(reservation.requestedQty());
        when(row.getHeldQty()).thenReturn(reservation.heldQty());
        when(row.getConsumedQty()).thenReturn(reservation.consumedQty());
        when(row.getReleasedQty()).thenReturn(reservation.releasedQty());
        when(row.getLineHeldQty()).thenReturn(reservation.heldQty());
        when(row.getLineConsumedQty()).thenReturn(reservation.consumedQty());
        when(row.getLineReleasedQty()).thenReturn(reservation.releasedQty());
        return row;
    }

    private record MapLine(UUID orderItemId, BigDecimal quantity) {
        static MapLine of(UUID id, BigDecimal qty) {
            return new MapLine(id, qty);
        }
    }

    private ReservationRepository.SelectionRow selection(String lines, String pricing, BigDecimal value,
                                                            String warehouse, UUID actor) {
        var row = mock(ReservationRepository.SelectionRow.class);
        when(row.getLines()).thenReturn(lines);
        when(row.getPricing()).thenReturn(pricing);
        when(row.getValue()).thenReturn(value);
        when(row.getWarehouseCode()).thenReturn(warehouse);
        when(row.getActorId()).thenReturn(actor);
        return row;
    }
}
