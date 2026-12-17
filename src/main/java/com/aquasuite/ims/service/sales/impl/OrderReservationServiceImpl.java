package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.dto.finance.response.OrderReceivableView;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.sales.request.OrderStockReservationRequest.Line;
import com.aquasuite.ims.dto.sales.request.OrderStockReservationRequest;
import com.aquasuite.ims.dto.sales.response.OrderStockReservationView;
import com.aquasuite.ims.dto.sales.response.ReservationManagementView.*;
import com.aquasuite.ims.dto.sales.response.ReservationManagementView;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;
import com.aquasuite.ims.entity.sales.OrderModificationRequest;
import com.aquasuite.ims.entity.sales.OrderModificationRequestItem;
import com.aquasuite.ims.enums.sales.*;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.sales.ProjectDepositErrorCode;
import com.aquasuite.ims.repository.sales.*;
import com.aquasuite.ims.repository.sales.OrderItemRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.ReservationRepository;
import com.aquasuite.ims.service.finance.PaymentService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.StockReservationService.*;
import com.aquasuite.ims.service.inventory.StockReservationService;
import com.aquasuite.ims.service.sales.OrderReservationService;
import com.aquasuite.ims.service.sales.helper.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static com.aquasuite.ims.exception.sales.ProjectDepositErrorCode.*;
import static com.aquasuite.ims.exception.sales.ReservationManagementErrorCode.*;

@Service
@RequiredArgsConstructor
public class OrderReservationServiceImpl implements OrderReservationService {
    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final ReservationRepository store;
    private final PaymentService finance;
    private final StockReservationService inventory;
    private final IamQueryService iam;
    private final ObjectMapper json;
    private final OrderModificationRequestRepository decisions;
    private final OrderModificationRequestItemRepository modificationItems;
    private static final String RELEASE_PREFIX = "UC36_RELEASE:";
    private final ReservationActorNames actorNames;

    /**
     * Đăng ký mục tiêu giữ theo các dòng đã lưu của đơn và kho WH_MAIN.
     *
     * @param order đơn hàng đã được tạo
     * @param source các dòng và số lượng cần đăng ký
     * @param actorId mã người thực hiện
     */
    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public void registerConvertedOrder(Order order, List<OrderItem> source, UUID actorId) {
        if (actorId == null) throw new AppException(CommonErrorCode.ACCESS_DENIED);
        eligible(order);
        List<Line> lines = normalize(source.stream()
                .map(item -> new Line(item.getOrderItemId(), item.getQuantity())).toList(), source);
        // JDBC selection must see the new JPA order/items in this same transaction.
        orders.flush();
        items.flush();
        store.insertSelection(order.getOrderId(), encode(lines), pricing(order,source), value(order,source,lines), actorId);
        store.setWarehouse(order.getOrderId(), "WH_MAIN");
    }

    /**
     * Tổng hợp mức cọc và tiến độ giữ theo dòng.
     *
     * @param orderId mã định danh đơn hàng
     * @return trạng thái giữ hàng của đơn
     */
    @Override
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public OrderStockReservationView get(UUID orderId) {
        Order order = requireOrder(orderId,actor());
        var selected = store.selection(orderId);
        List<OrderItem> source = items.findByOrderId(orderId);
        boolean reviewRequired = requiresReview(orderId);
        boolean scopeChanged = selected.isPresent() && !reviewRequired && isPricingChanged(order,source,selected.get());
        return view(order,selected,payment(order),scopeChanged,reviewRequired);
    }

    /**
     * Kiểm tra đơn đã có mục tiêu giữ hàng được lưu chưa.
     *
     * @param orderId mã định danh đơn hàng
     * @return true nếu đơn đã có mục tiêu giữ
     */
    @Override
    @Transactional(readOnly=true)
    public boolean hasSelection(UUID orderId) {
        return orderId != null && store.selection(orderId).isPresent();
    }

    /**
     * Lưu hoặc đối chiếu mục tiêu giữ và phân bổ khi đơn đã đạt mức cọc.
     *
     * @param orderId mã định danh đơn hàng
     * @param request các dòng, kho và mã yêu cầu
     * @param synchronize true để đồng bộ theo mục tiêu đã lưu
     * @return trạng thái giữ hàng của đơn
     */
    @Override
    @Transactional
    public OrderStockReservationView apply(UUID orderId, OrderStockReservationRequest request, boolean synchronize) {
        UserSummaryDto actor = actor();
        validate(request);
        // Request first, then order; avoids cross-order reuse of a key racing the unique constraint.
        store.lockRequest("uc29:" + request.requestId());
        orders.findByIdForUpdate(orderId);
        Order order = requireOrder(orderId,actor);
        List<OrderItem> source = source(orderId);
        List<Line> lines = normalize(request.lines(),source);
        String payload = encode(List.of(orderId,synchronize ? "SYNC" : "REQUEST",request.warehouseCode(),lines));
        Optional<String> prior = store.operation(request.requestId());
        if (prior.isPresent() && !prior.get().equals(payload)) fail(IDEMPOTENCY_CONFLICT);
        var selected = store.selection(orderId);
        if (selected.isEmpty()) {
            if (synchronize) fail(RESERVATION_REQUEST_REQUIRED);
            // Existing reservations from another workflow require explicit reconciliation, not adoption.
            if (!inventory.findByOrder(orderId).isEmpty()) fail(RESERVATION_SELECTION_CONFLICT);
            store.insertSelection(orderId,encode(lines),pricing(order,source),value(order,source,lines),actor.id());
            store.setWarehouse(orderId,request.warehouseCode());
            selected = store.selection(orderId);
        }
        if (!selected.orElseThrow().getLines().equals(encode(lines))) fail(RESERVATION_SELECTION_CONFLICT);
        if (selected.get().getWarehouseCode() == null) {
            store.setWarehouse(orderId,request.warehouseCode());
            selected = store.selection(orderId);
        }
        if (!Objects.equals(selected.orElseThrow().getWarehouseCode(),request.warehouseCode())) fail(RESERVATION_SELECTION_CONFLICT);
        checkPricing(order,source,selected.get());
        OrderReceivableView payment = payment(order);
        if (payment.depositSatisfied()) {
            allocate(orderId,source,lines,request.requestId(),request.warehouseCode(),actor.id(),order.isReserveStockAfterDeposit());
        }
        if (prior.isEmpty()) store.recordOperation(request.requestId(),orderId,payload,actor.id());
        return view(order,selected,payment);
    }

    /**
     * Đối chiếu mục tiêu giữ với số lượng dòng hiện tại của đơn.
     *
     * @param orderId mã định danh đơn hàng
     * @return trạng thái giữ hàng của đơn
     */
    @Override
    @Transactional
    public OrderStockReservationView reconcile(UUID orderId) {
        UserSummaryDto actor = actor();
        orders.findByIdForUpdate(orderId);
        Order order = requireOrder(orderId,actor);
        if (requiresReview(orderId)) fail(RESERVATION_SELECTION_CONFLICT);
        synchronizeAmendedOrder(order,actor.id());
        return get(orderId);
    }

    /**
     * Đồng bộ số lượng, giá và phần tồn giữ sau khi thay đổi dòng đơn.
     *
     * @param order đơn hàng sau chỉnh sửa
     * @param actorId mã người thực hiện
     */
    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public void synchronizeAmendedOrder(Order order, UUID actorId) {
        if (order == null || order.getOrderId() == null) return;
        UUID orderId = order.getOrderId();
        var selectedOpt = store.selection(orderId);
        if (selectedOpt.isEmpty() || requiresReview(orderId)) return;
        if (!isEligible(order)) return;
        orders.flush();
        items.flush();
        List<OrderItem> currentItems = items.findByOrderId(orderId).stream()
                .filter(i -> i.getOrderItemId() != null && i.getVariantId() != null
                        && i.getQuantity() != null && i.getQuantity().signum() > 0
                        && i.getLineTotal() != null && i.getLineTotal().signum() >= 0)
                .toList();
        if (currentItems.isEmpty()) return;

        var existingSelection = selectedOpt.get();
        UUID effectiveActor = actorId != null ? actorId : existingSelection.getActorId();
        String warehouse = existingSelection.getWarehouseCode() != null ? existingSelection.getWarehouseCode() : "WH_MAIN";

        List<Line> newLines = resolveAmendedLines(order, currentItems, existingSelection);
        Map<UUID, BigDecimal> targetByItem = new HashMap<>();
        newLines.forEach(l -> targetByItem.put(l.orderItemId(), l.quantity()));

        Map<UUID, UUID> variantByExistingItem = new LinkedHashMap<>();
        for (var reservation : inventory.findByOrder(orderId)) {
            variantByExistingItem.putIfAbsent(reservation.orderItemId(), reservation.variantId());
        }
        UUID syncBatchKey = UUID.randomUUID();
        for (var entry : variantByExistingItem.entrySet()) {
            BigDecimal targetQty = targetByItem.getOrDefault(entry.getKey(), BigDecimal.ZERO);
            inventory.syncOrderLineTarget(syncBatchKey, orderId, entry.getKey(), entry.getValue(),
                    targetQty, "Điều chỉnh giữ hàng theo thay đổi hóa đơn nháp", effectiveActor);
        }

        store.updateSelection(orderId, encode(newLines), pricing(order, currentItems),
                value(order, currentItems, newLines), effectiveActor);
        if (existingSelection.getWarehouseCode() == null) {
            store.setWarehouse(orderId, warehouse);
        }
        OrderReceivableView payment = payment(order);
        if (payment.depositSatisfied()) {
            allocate(orderId, currentItems, newLines, UUID.randomUUID(), warehouse, effectiveActor,
                    order.isReserveStockAfterDeposit());
        } else {
            store.clearFailures(orderId);
        }
    }

    private List<Line> resolveAmendedLines(Order order, List<OrderItem> currentItems,
                                           ReservationRepository.SelectionRow existingSelection) {
        if (order.isReserveStockAfterDeposit()) {
            return normalize(currentItems.stream()
                    .map(i -> new Line(i.getOrderItemId(), i.getQuantity())).toList(), currentItems);
        }
        Map<UUID, OrderItem> byId = new HashMap<>();
        currentItems.forEach(i -> byId.put(i.getOrderItemId(), i));
        List<Line> retained = new ArrayList<>();
        for (Line prior : decode(existingSelection.getLines())) {
            OrderItem item = byId.get(prior.orderItemId());
            if (item != null) {
                BigDecimal clamped = prior.quantity().min(item.getQuantity());
                if (clamped.signum() > 0) retained.add(new Line(item.getOrderItemId(), clamped));
            }
        }
        if (retained.isEmpty()) {
            currentItems.forEach(i -> retained.add(new Line(i.getOrderItemId(), i.getQuantity())));
        }
        return normalize(retained, currentItems);
    }

    /**
     * Đọc mục tiêu đã đăng ký và giữ hàng khi tiền đã xác minh đạt mức cọc.
     *
     * @param orderId mã định danh đơn hàng
     * @param operationId mã tác vụ dùng để nhận diện lần phân bổ
     */
    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public void allocateAutomatically(UUID orderId, UUID operationId) {
        orders.findByIdForUpdate(orderId);
        var selected = store.selection(orderId);
        if (selected.isEmpty()) return;
        Order order = orders.findById(orderId).orElseThrow(() -> new AppException(ORDER_NOT_FOUND));
        eligible(order);
        List<OrderItem> source = source(orderId);
        checkPricing(order,source,selected.get());
        if (selected.get().getWarehouseCode() == null || selected.get().getActorId() == null) fail(RESERVATION_SELECTION_CONFLICT);
        List<Line> lines = normalize(decode(selected.get().getLines()),source);
        if (!payment(order).depositSatisfied()) return;
        allocate(orderId,source,lines,operationId,selected.get().getWarehouseCode(),selected.get().getActorId(),order.isReserveStockAfterDeposit());
    }

    /**
     * Tạo lệnh giữ theo từng dòng và chọn nhánh kiểm tra tồn theo điều khoản của đơn.
     *
     * @param orderId mã định danh đơn hàng
     * @param source các dòng hiện tại của đơn
     * @param lines mục tiêu giữ đã chuẩn hóa
     * @param operationId mã thao tác phân bổ
     * @param warehouse mã kho
     * @param actorId mã người thực hiện
     * @param deferred true để dùng nhánh giữ sau cọc có bảo toàn phần giữ legacy
     */
    private void allocate(UUID orderId,List<OrderItem> source,List<Line> lines,UUID operationId,String warehouse,UUID actorId,boolean deferred) {
        // UC36: an approved reduction/cancellation invalidates the old immutable UC29 target.
        if (requiresReview(orderId)) fail(RESERVATION_SELECTION_CONFLICT);
        Map<UUID,BigDecimal> releasedByItem = new HashMap<>();
        inventory.findByOrder(orderId).forEach(r -> releasedByItem.merge(r.orderItemId(), r.releasedQty(), BigDecimal::add));
        Map<UUID,OrderItem> byId = new HashMap<>();
        source.forEach(i -> byId.put(i.getOrderItemId(),i));
        List<Line> allocation = new ArrayList<>(lines);
        allocation.sort(Comparator.comparing((Line l) -> byId.get(l.orderItemId()).getVariantId()).thenComparing(Line::orderItemId));
        for (Line line : allocation) {
            UUID key = UUID.nameUUIDFromBytes(("uc29:"+operationId+":"+line.orderItemId()).getBytes(StandardCharsets.UTF_8));
            BigDecimal targetQty = line.quantity().add(releasedByItem.getOrDefault(line.orderItemId(), BigDecimal.ZERO));
            var command = new StockReservationService.Reserve(key,orderId,line.orderItemId(),
                    byId.get(line.orderItemId()).getVariantId(),warehouse,targetQty,actorId);
            if (deferred) inventory.reserveDeferredDeposit(command);
            else inventory.reserveForDeposit(command);
        }
        store.clearFailures(orderId);
    }

    private UserSummaryDto actor() {
        UserSummaryDto actor = iam.getCurrentUser();
        if (actor == null || actor.id() == null || actor.roles() == null || actor.roles().stream()
                .noneMatch(Set.of("SHOP_OWNER","ADMIN","SUPER_ADMIN","SALES_STAFF")::contains)) {
            throw new AppException(CommonErrorCode.ACCESS_DENIED);
        }
        return actor;
    }
    private Order requireOrder(UUID id,UserSummaryDto actor) {
        Order order = orders.findById(id).orElseThrow(() -> new AppException(ORDER_NOT_FOUND));
        boolean owner = actor.roles().stream().anyMatch(Set.of("SHOP_OWNER","ADMIN","SUPER_ADMIN")::contains);
        if (!owner && !actor.id().equals(order.getSalesStaffId())) throw new AppException(CommonErrorCode.ACCESS_DENIED);
        eligible(order);
        return order;
    }
    private void eligible(Order order) {
        if (!isEligible(order)) fail(ORDER_NOT_ELIGIBLE);
    }

    private boolean isEligible(Order order) {
        return ("CONFIRMED".equals(order.getOrderStatus()) || "PROCESSING".equals(order.getOrderStatus()))
                && order.getCustomerId() != null && order.getTotalAmount() != null && order.getTotalAmount().signum() > 0;
    }

    private boolean requiresReview(UUID orderId) {
        return decisions.existsByOrderIdAndRequestStatusInAndRequestTypeIn(orderId,
                Set.of(OrderModificationRequestStatus.PENDING_CANCEL, OrderModificationRequestStatus.APPROVED),
                Set.of(OrderModificationRequestType.FULL_CANCELLATION, OrderModificationRequestType.ITEM_CHANGE));
    }
    private List<OrderItem> source(UUID id) {
        List<OrderItem> source = items.findByOrderId(id);
        if (source.isEmpty() || source.stream().anyMatch(i -> i.getOrderItemId() == null || i.getVariantId() == null
                || i.getQuantity() == null || i.getQuantity().signum() < 0
                || i.getLineTotal() == null || i.getLineTotal().signum() < 0)) fail(ORDER_NOT_ELIGIBLE);
        // UC26 retains removed/replaced rows with quantity zero for history.
        // They are not part of the effective order or its reservation value.
        List<OrderItem> active = source.stream().filter(i -> i.getQuantity().signum() > 0).toList();
        if (active.isEmpty()) fail(ORDER_NOT_ELIGIBLE);
        return active;
    }
    private void validate(OrderStockReservationRequest r) {
        if (r == null || r.requestId() == null || r.warehouseCode() == null
                || !r.warehouseCode().matches("[A-Z0-9_-]{1,50}") || r.lines() == null
                || r.lines().isEmpty() || r.lines().size()>200) fail(INVALID_REQUEST);
    }
    private List<Line> normalize(List<Line> lines,List<OrderItem> source) {
        Map<UUID,OrderItem> byId = new HashMap<>();
        source.forEach(i -> byId.put(i.getOrderItemId(),i));
        Set<UUID> seen = new HashSet<>();
        List<Line> result = new ArrayList<>();
        for (Line l : lines) {
            if (l == null || l.orderItemId() == null || !seen.add(l.orderItemId()) || !byId.containsKey(l.orderItemId())
                    || l.quantity() == null || l.quantity().signum() <= 0 || l.quantity().stripTrailingZeros().scale()>2
                    || l.quantity().compareTo(new BigDecimal("9999999999.99"))>0
                    || l.quantity().compareTo(byId.get(l.orderItemId()).getQuantity())>0) fail(INVALID_REQUEST);
            result.add(new Line(l.orderItemId(),l.quantity().stripTrailingZeros()));
        }
        result.sort(Comparator.comparing(Line::orderItemId));
        return List.copyOf(result);
    }
    private String pricing(Order order,List<OrderItem> source) {
        return encode(List.of(order.getTotalAmount().stripTrailingZeros(),source.stream()
                .sorted(Comparator.comparing(OrderItem::getOrderItemId))
                .map(i -> List.of(i.getOrderItemId(),i.getVariantId(),i.getQuantity().stripTrailingZeros(),
                        i.getLineTotal().stripTrailingZeros())).toList()));
    }
    private boolean isPricingChanged(Order order,List<OrderItem> rawSource,ReservationRepository.SelectionRow selected) {
        if (rawSource.isEmpty() || rawSource.stream().anyMatch(i -> i.getOrderItemId() == null || i.getVariantId() == null
                || i.getQuantity() == null || i.getQuantity().signum() < 0
                || i.getLineTotal() == null || i.getLineTotal().signum() < 0)) return true;
        List<OrderItem> active = rawSource.stream().filter(i -> i.getQuantity().signum() > 0).toList();
        if (active.isEmpty()) return true;
        return !Objects.equals(selected.getPricing(), pricing(order,active));
    }
    private void checkPricing(Order order,List<OrderItem> source,ReservationRepository.SelectionRow selected) {
        if (!selected.getPricing().equals(pricing(order,source))) fail(RESERVATION_SELECTION_CONFLICT);
    }
    private BigDecimal value(Order order,List<OrderItem> source,List<Line> lines) {
        Map<UUID,BigDecimal> selected = new HashMap<>();
        lines.forEach(l -> selected.put(l.orderItemId(),l.quantity()));
        BigDecimal all=BigDecimal.ZERO,part=BigDecimal.ZERO;
        for (OrderItem i : source) {
            all=all.add(i.getLineTotal());
            part=part.add(i.getLineTotal().multiply(selected.getOrDefault(i.getOrderItemId(),BigDecimal.ZERO))
                    .divide(i.getQuantity(),MathContext.DECIMAL128));
        }
        if (all.signum()<=0 || part.signum()<=0) fail(INVALID_REQUEST);
        BigDecimal result=order.getTotalAmount().multiply(part).divide(all,2,RoundingMode.HALF_UP);
        if (result.signum()<=0) fail(INVALID_REQUEST);
        return result;
    }
    /**
     * Đọc mức cọc và số tiền đã xác minh của đơn qua dịch vụ công nợ.
     *
     * @param order đơn hàng cần kiểm tra
     * @return thông tin công nợ và kết quả đạt mức cọc
     */
    private OrderReceivableView payment(Order order) {
        return finance.getOrderReceivable(order.getOrderId())
                .orElseThrow(() -> new AppException(INTEGRATION_UNAVAILABLE));
    }
    private OrderStockReservationView view(Order order,Optional<ReservationRepository.SelectionRow> selected,OrderReceivableView payment) {
        return view(order, selected, payment, false, requiresReview(order.getOrderId()));
    }
    private OrderStockReservationView view(Order order,Optional<ReservationRepository.SelectionRow> selected,
                                           OrderReceivableView payment,boolean scopeChanged,boolean reviewRequired) {
        BigDecimal value=selected.map(ReservationRepository.SelectionRow::getValue).orElse(BigDecimal.ZERO);
        boolean funded=payment.depositSatisfied();
        var reservations=inventory.findByOrder(order.getOrderId());
        String depositStatus=selected.isEmpty() ? "NOT_REQUESTED" : funded ? "SATISFIED"
                : payment.verifiedPaid().signum()>0 ? "PARTIALLY_PAID"
                : payment.pendingAmount().signum()>0 ? "PENDING_VERIFICATION" : "AWAITING_DEPOSIT";
        var job=store.latestAllocation(order.getOrderId());
        String allocationStatus=selected.isEmpty() ? "NOT_REQUESTED" : !funded ? "AWAITING_DEPOSIT"
                : job.map(a -> "FAILED".equals(a.getStatus()) ? "FAILED" : "PENDING".equals(a.getStatus()) ? "PENDING" : "COMPLETED")
                        .orElse(reservations.isEmpty() ? "PENDING" : "COMPLETED");
        return new OrderStockReservationView(order.getOrderId(),selected.isPresent(),value,payment,
                status(selected.isPresent(),funded,reservations),
                selected.map(s -> decode(s.getLines())).orElse(List.of()),reservations,
                depositStatus,allocationStatus,
                job.filter(a -> "FAILED".equals(a.getStatus())).map(ReservationRepository.AllocationRow::getErrorCode).orElse(null),
                selected.map(ReservationRepository.SelectionRow::getWarehouseCode).orElse(null),
                job.map(ReservationRepository.AllocationRow::getId).orElse(null),
                lineStatuses(selected.map(s -> decode(s.getLines())).orElse(List.of()),funded,reservations,reviewRequired),
                scopeChanged);
    }
    private List<OrderStockReservationView.LineStatus> lineStatuses(List<Line> lines,boolean funded,
            List<StockReservationService.Reservation> reservations,boolean reviewRequired) {
        return lines.stream().map(line -> {
            var matching=reservations.stream().filter(r -> r.orderItemId().equals(line.orderItemId())).toList();
            BigDecimal held=matching.stream().map(StockReservationService.Reservation::heldQty).reduce(BigDecimal.ZERO,BigDecimal::add);
            BigDecimal consumed=matching.stream().map(StockReservationService.Reservation::consumedQty).reduce(BigDecimal.ZERO,BigDecimal::add);
            BigDecimal released=matching.stream().map(StockReservationService.Reservation::releasedQty).reduce(BigDecimal.ZERO,BigDecimal::add);
            BigDecimal waiting=(!reviewRequired && !matching.isEmpty())
                    ? matching.getFirst().waitingQty()
                    : line.quantity().subtract(held).subtract(consumed).subtract(released).max(BigDecimal.ZERO);
            String state=!funded ? "AWAITING_DEPOSIT" : matching.isEmpty() ? "RESERVATION_PENDING"
                    : held.signum()>0 ? (waiting.signum()>0 ? "PARTIALLY_HELD" : "HELD")
                    : waiting.signum()>0 ? "WAITING_STOCK" : consumed.signum()>0 ? "CONSUMED" : "RELEASED";
            return new OrderStockReservationView.LineStatus(line.orderItemId(),line.quantity(),held,waiting,state);
        }).toList();
    }
    private String status(boolean requested, boolean funded, List<StockReservationService.Reservation> reservations) {
        if (!requested) return "NOT_REQUESTED";
        if (!funded) return "AWAITING_DEPOSIT";
        if (reservations.isEmpty()) return "RESERVATION_PENDING";
        boolean hasHeld = reservations.stream().anyMatch(r -> r.heldQty().signum() > 0);
        if (reservations.stream().anyMatch(r -> r.waitingQty().signum() > 0)) {
            return hasHeld ? "PARTIALLY_HELD" : "WAITING_STOCK";
        }
        if (hasHeld) return "HELD";
        return reservations.stream().anyMatch(r -> r.consumedQty().signum() > 0) ? "CONSUMED" : "RELEASED";
    }
    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot encode reservation request",e); }
    }
    private List<Line> decode(String value) {
        try { return json.readValue(value,new TypeReference<List<Line>>() {}); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Invalid stored reservation request",e); }
    }
    private void fail(ProjectDepositErrorCode code) { throw new AppException(code); }

    /**
     * Tổng hợp lịch sử giữ hàng và các quyết định nhả hàng của đơn.
     *
     * @param orderId mã định danh đơn hàng
     * @return dữ liệu lịch sử giữ hàng
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReservationManagementView history(UUID orderId) {
        actor(false);
        if (!orders.existsById(orderId)) throw new AppException(ORDER_NOT_FOUND);
        var reservations = inventory.findByOrder(orderId);
        List<Activity> activities = reservations.stream().flatMap(r -> inventory.history(r.reservationId()).stream())
                .sorted(Comparator.comparing(Activity::createdAt).thenComparing(Activity::requestId)).toList();
        var requests = decisions.findByOrderIdOrderByCreatedAtAsc(orderId).stream().map(d -> {
            var result = findRelease(d.getModificationRequestId()).orElse(null);
            String state = result != null ? "COMPLETED"
                    : d.getRequestType() == OrderModificationRequestType.ADDRESS_CHANGE ? "NOT_APPLICABLE"
                    : d.getRequestStatus() == OrderModificationRequestStatus.REJECTED ? "NOT_APPLICABLE"
                    : d.getRequestStatus() == OrderModificationRequestStatus.PENDING_CANCEL ? "PENDING_UC26_COMPLETION"
                    : d.getRequestStatus() == OrderModificationRequestStatus.APPROVED ? "PENDING_RELEASE" : "PENDING_APPROVAL";
            return new Decision(d.getModificationRequestId(), d.getRequestType().name(), d.getRequestStatus().name(),
                    d.getRequestedBy(), d.getCreatedAt(), d.getCustomerReason(), d.getReviewedBy(), d.getReviewedAt(),
                    d.getDecisionNote(), state, result);
        }).toList();
        Set<UUID> actorIds = new HashSet<>();
        activities.forEach(activity -> actorIds.add(activity.actorId()));
        requests.forEach(request -> {
            actorIds.add(request.requestedBy());
            actorIds.add(request.reviewedBy());
            if (request.release() != null) actorIds.add(request.release().executedBy());
        });
        actorIds.remove(null);
        return new ReservationManagementView(orderId, reservations, activities, requests,
                actorNames.resolve(actorIds));
    }

    /**
     * Áp dụng quyết định giảm hoặc hủy đã duyệt để giải phóng phần hàng còn giữ.
     *
     * @param orderId mã định danh đơn hàng
     * @param decisionId mã quyết định đã duyệt
     * @return kết quả giải phóng theo từng dòng
     */
    @Override
    @Transactional
    public ReleaseResult release(UUID orderId, UUID decisionId) {
        var executor = actor(true);
        orders.findByIdForUpdate(orderId).orElseThrow(() -> new AppException(ORDER_NOT_FOUND));
        var decision = decisions.findByIdForUpdate(decisionId)
                .orElseThrow(() -> new AppException(DECISION_NOT_FOUND));
        if (!orderId.equals(decision.getOrderId())) throw new AppException(INVALID_APPROVAL);
        var prior = findRelease(decisionId);
        if (prior.isPresent()) return prior.get();
        if (decision.getRequestStatus() != OrderModificationRequestStatus.APPROVED
                || decision.getReviewedBy() == null || decision.getReviewedAt() == null
                || !reviewedByOwner(decision.getReviewedBy())) {
            throw new AppException(INVALID_APPROVAL);
        }
        boolean full = decision.getRequestType() == OrderModificationRequestType.FULL_CANCELLATION;
        Map<UUID, OrderModificationRequestItem> reductions = reductions(decision, full);
        var reservations = inventory.findByOrder(orderId).stream()
                .sorted(Comparator.comparing(Reservation::variantId).thenComparing(Reservation::orderItemId)
                        .thenComparing(Reservation::reservationId)).toList();
        List<ReleasedLine> resultLines = new ArrayList<>();
        for (var r : reservations) {
            var line = reductions.get(r.orderItemId());
            if (!full && line == null) continue;
            if (!"WH_MAIN".equals(r.warehouseCode()) || r.consumedQty().signum() > 0
                    || (!full && (!r.variantId().equals(line.getOriginalVariantId())
                    || r.requestedQty().compareTo(line.getOriginalQuantity()) > 0))) {
                throw new AppException(REVIEW_REQUIRED);
            }
            BigDecimal retained = full || line.getChangeAction() == OrderModificationItemAction.REMOVE
                    ? BigDecimal.ZERO : line.getRequestedQuantity();
            // Keep enough held stock for the retained order quantity; waiting units are never released.
            BigDecimal quantity = r.heldQty().subtract(retained).max(BigDecimal.ZERO);
            if (quantity.signum() > 0) {
                UUID key = UUID.nameUUIDFromBytes(("uc36:" + decisionId + ":" + r.reservationId())
                        .getBytes(StandardCharsets.UTF_8));
                inventory.release(new Release(key, r.reservationId(), quantity,
                        "Approved UC26 decision " + decisionId, executor.id()));
            }
            resultLines.add(new ReleasedLine(r.reservationId(), r.orderItemId(), quantity));
        }
        var result = new ReleaseResult(decisionId, orderId, executor.id(), Instant.now(), List.copyOf(resultLines));
        store.recordRelease(result.decisionId(), result.orderId(), result.executedBy(),
                result.executedAt(), RELEASE_PREFIX + encode(result));
        return result;
    }

    private Optional<ReleaseResult> findRelease(UUID decisionId) {
        return store.operation(decisionId).map(payload -> {
            if (!payload.startsWith(RELEASE_PREFIX)) {
                throw new IllegalStateException("Reservation operation ID belongs to another operation");
            }
            try {
                return json.readValue(payload.substring(RELEASE_PREFIX.length()), ReleaseResult.class);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Invalid reservation release result", e);
            }
        });
    }

    private Map<UUID, OrderModificationRequestItem> reductions(OrderModificationRequest d, boolean full) {
        if (full) return Map.of();
        if (d.getRequestType() != OrderModificationRequestType.ITEM_CHANGE) throw new AppException(REVIEW_REQUIRED);
        var lines = modificationItems.findByModificationRequestIdOrderByCreatedAtAsc(d.getModificationRequestId());
        if (lines.isEmpty()) throw new AppException(REVIEW_REQUIRED);
        Map<UUID, OrderModificationRequestItem> result = new HashMap<>();
        for (var l : lines) {
            if (l.getOrderItemId() == null || l.getOriginalVariantId() == null || l.getOriginalQuantity() == null
                    || l.getOriginalQuantity().signum() <= 0 || result.put(l.getOrderItemId(), l) != null
                    || l.getOriginalQuantity().stripTrailingZeros().scale() > 2
                    || (l.getChangeAction() == OrderModificationItemAction.REMOVE
                        && l.getRequestedQuantity() != null && l.getRequestedQuantity().signum() != 0)
                    || (l.getRequestedVariantId() != null && !l.getRequestedVariantId().equals(l.getOriginalVariantId()))
                    || (l.getChangeAction() != OrderModificationItemAction.REMOVE
                        && l.getChangeAction() != OrderModificationItemAction.REDUCE)
                    || (l.getChangeAction() == OrderModificationItemAction.REDUCE
                        && (l.getRequestedQuantity() == null || l.getRequestedQuantity().signum() < 0
                            || l.getRequestedQuantity().compareTo(l.getOriginalQuantity()) >= 0
                            || l.getRequestedQuantity().stripTrailingZeros().scale() > 2))) {
                throw new AppException(REVIEW_REQUIRED);
            }
        }
        return result;
    }

    private UserSummaryDto actor(boolean write) {
        var user = iam.getCurrentUser();
        if (user == null || user.id() == null || user.roles() == null
                || (write ? !hasRole(user, "SHOP_OWNER") : user.roles().stream().noneMatch(
                        Set.of("SHOP_OWNER", "ADMIN", "SUPER_ADMIN", "SALES_STAFF", "ACCOUNTANT")::contains))) {
            throw new AppException(CommonErrorCode.ACCESS_DENIED);
        }
        return user;
    }

    private boolean reviewedByOwner(UUID reviewer) {
        try { return hasRole(iam.getUserById(reviewer), "SHOP_OWNER"); }
        catch (AppException missing) {
            if (missing.getErrorCode() == CommonErrorCode.UNAUTHORIZED
                    || missing.getErrorCode() == CommonErrorCode.RESOURCE_NOT_FOUND) return false;
            throw missing;
        }
    }

    private boolean hasRole(UserSummaryDto user, String role) {
        return user != null && user.roles() != null && user.roles().contains(role);
    }

}
