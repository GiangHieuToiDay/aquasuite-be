package com.aquasuite.ims.service.fulfillment.impl;

import com.aquasuite.ims.service.fulfillment.DeliveryIssueService;
import com.aquasuite.ims.dto.inventory.command.StockDispatchCommand;
import com.aquasuite.ims.dto.inventory.response.StockDispatchResult;

import com.aquasuite.ims.entity.fulfillment.*;
import com.aquasuite.ims.exception.fulfillment.FulfillmentErrorCode;
import com.aquasuite.ims.dto.fulfillment.request.DeliveryIssueRequest;
import com.aquasuite.ims.repository.fulfillment.*;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.service.inventory.*;
import com.aquasuite.ims.service.finance.CodService;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class DeliveryIssueServiceImpl implements DeliveryIssueService {
    private static final Set<String> UNCONFIRMED_STATUSES = Set.of("DRAFT", "CANCELLED");

    private final SalesQueryService sales;
    private final InventoryService stock;
    private final StockReservationService reservations;
    private final CatalogLookupService catalog;
    private final CodService finance;
    private final IamQueryService iam;
    private final DeliveryRepository deliveries;
    private final DeliveryItemRepository items;

    /**
     * Liệt kê hóa đơn đã phát hành để chọn nguồn lập đợt giao.
     *
     * @param orderId mã định danh đơn hàng
     * @return danh sách hóa đơn đã phát hành
     */
    @Transactional(readOnly = true)
    @Override
    public List<SalesQueryService.InvoiceSummary> issuedInvoices(UUID orderId) {
        actor();
        sales.read(orderId);
        return sales.issuedInvoices(orderId);
    }

    /**
     * Xác định hóa đơn nguồn từ đơn và tính các dòng còn có thể giao.
     *
     * @param orderId mã định danh đơn hàng
     * @return thông tin hóa đơn và số lượng có thể giao
     */
    @Transactional
    @Override
    public Candidates candidates(UUID orderId) {
        actor();
        return invoiceCandidatesView(sales.invoiceForOrder(orderId));
    }

    /**
     * Tính các dòng còn có thể giao từ hóa đơn được chọn.
     *
     * @param invoiceId mã định danh hóa đơn nguồn
     * @return thông tin đợt giao dự kiến và các dòng có thể giao
     */
    @Transactional
    @Override
    public Candidates invoiceCandidates(UUID invoiceId) {
        actor();
        return invoiceCandidatesView(sales.invoice(invoiceId));
    }

    /**
     * Đối chiếu lượng đã xuất theo đơn và hóa đơn với hàng giữ và tồn khả dụng.
     *
     * @param invoice hóa đơn nguồn đã đọc
     * @return dữ liệu đề xuất lập đợt giao
     */
    private Candidates invoiceCandidatesView(SalesQueryService.Invoice invoice) {
        UUID orderId=invoice.orderId();
        var order = sales.lock(orderId);
        var invoiceQty=invoiceQuantities(invoice,order);
        var invoiceIssued=quantities(deliveries.issuedForInvoice(invoice.invoiceId()));
        var issued = quantities(deliveries.issued(orderId));
        var held = reservations.findByOrder(orderId);
        var lines = order.lines().stream().filter(l -> invoiceQty.containsKey(l.orderItemId())).map(l -> {
            BigDecimal out = issued.getOrDefault(l.orderItemId(),BigDecimal.ZERO);
            var sku = catalog.getSkuSummary(l.variantId()).orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND));
            var inv = stock.getStockSummary(l.variantId());
            BigDecimal own = heldForLine(held, l.orderItemId(), l.variantId(), "WH_MAIN");
            return new Candidate(l.orderItemId(),l.variantId(),l.sku(),l.productName(),l.quantity(),out,
                    remainingQuantity(l, invoiceQty.get(l.orderItemId()), out,
                            invoiceIssued.getOrDefault(l.orderItemId(), BigDecimal.ZERO)).max(BigDecimal.ZERO),own,
                    inv.filter(i -> "WH_MAIN".equals(i.warehouseCode())).map(i -> i.availableQty()).orElse(BigDecimal.ZERO),
                    Boolean.TRUE.equals(sku.serialTracking()));
        }).toList();
        return new Candidates(orderId,order.orderCode(),order.deliveryAddress(),
                isEligible(order),lines,invoice.invoiceId(),invoice.invoiceCode(),finance.available(orderId,commitments(orderId)));
    }

    /**
     * Creates a draft from an issued invoice or from an order with a single issued invoice.
     */
    @Transactional
    @Override
    public Result create(UUID sourceId, DraftSource source, DeliveryIssueRequest request) {
        UUID actor = actor();
        var sourceInvoice = switch (source) {
            case ORDER -> sales.invoiceForOrder(sourceId);
            case INVOICE -> sales.invoice(sourceId);
        };
        UUID orderId = source == DraftSource.ORDER ? sourceId : sourceInvoice.orderId();
        UUID invoiceId = source == DraftSource.INVOICE ? sourceId : sourceInvoice.invoiceId();
        deliveries.lockRequest("delivery-create:" + request.deliveryId());
        var order = sales.lock(orderId);
        var invoice=sales.lockInvoice(invoiceId);
        var invoiceQty = invoiceQuantities(invoice, order);
        var prior = deliveries.findById(request.deliveryId());
        if (prior.isPresent()) {
            if (!invoiceId.equals(prior.get().getSalesInvoiceId()) || !same(prior.get(),orderId,actor,request)) throw conflict();
            return result(prior.get());
        }
        eligible(order);
        validateCod(orderId, request.codAmount());
        List<DeliveryItem> details = prepareItems(order, invoice.invoiceId(), invoiceQty, request);
        var d = Delivery.builder().deliveryId(request.deliveryId()).deliveryCode("DL-"+request.deliveryId())
                .orderId(orderId).salesInvoiceId(invoiceId).warehouseCode(request.warehouseCode()).batchNo(deliveries.maxBatchNo(orderId).orElse(0) + 1)
                .recipientName(request.recipientName()).recipientPhone(request.recipientPhone())
                .deliveryAddress(request.deliveryAddress()).scheduledDate(request.scheduledDate())
                .codAmount(request.codAmount()).codRequired(request.codAmount().signum()>0)
                .note(request.note()).createdBy(actor).build();
        deliveries.saveAndFlush(d);
        items.saveAllAndFlush(details);
        return result(d);
    }

    private List<DeliveryItem> prepareItems(SalesQueryService.Snapshot order, UUID invoiceId,
                                            Map<UUID, BigDecimal> invoiceQty, DeliveryIssueRequest request) {
        UUID orderId = order.orderId();
        var invoiceIssued = quantities(deliveries.issuedForInvoice(invoiceId));
        if (request.items().stream().map(DeliveryIssueRequest.Line::orderItemId).distinct().count() != request.items().size()) throw invalid();
        var ordered = order.lines().stream().collect(java.util.stream.Collectors.toMap(SalesQueryService.Line::orderItemId,l -> l));
        var out = quantities(deliveries.issued(orderId));
        List<DeliveryItem> details = new ArrayList<>();
        for (var l : request.items()) {
            if (l.quantity() == null || l.quantity().signum() <= 0) {
                throw invalid();
            }
            var source = ordered.get(l.orderItemId());
            validateSourceQuantity(source, l.quantity(), invoiceQty.get(l.orderItemId()),
                    out.getOrDefault(l.orderItemId(), BigDecimal.ZERO),
                    invoiceIssued.getOrDefault(l.orderItemId(), BigDecimal.ZERO));
            var sku = catalog.getSkuSummary(source.variantId()).orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND));
            if (Boolean.TRUE.equals(sku.serialTracking())) throw new AppException(
                    com.aquasuite.ims.exception.fulfillment.FulfillmentErrorCode.SERIAL_DISPATCH_UNSUPPORTED);
            var inv = stock.getStockSummary(source.variantId()).filter(i -> "WH_MAIN".equals(i.warehouseCode()))
                    .orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND));
            details.add(DeliveryItem.builder().deliveryId(request.deliveryId()).orderItemId(l.orderItemId())
                    .variantId(source.variantId()).inventoryId(inv.inventoryId()).quantity(l.quantity()).serialNumbers(List.of()).build());
        }
        return details;
    }

    private void validateCod(UUID orderId, BigDecimal amount) {
        if (amount.compareTo(finance.available(orderId, commitments(orderId))) > 0)
            throw new AppException(FulfillmentErrorCode.COD_LIMIT_EXCEEDED);
    }

    /**
     * Cập nhật đợt giao nháp và kiểm tra lại các dòng với hóa đơn nguồn.
     *
     * @param id mã định danh đợt giao
     * @param request dữ liệu nháp cần cập nhật
     * @return đợt giao sau cập nhật
     */
    @Transactional
    @Override
    public Result update(UUID id, DeliveryIssueRequest request) {
        actor();
        if (!id.equals(request.deliveryId())) throw invalid();
        var order = sales.lock(requiredOrder(id));
        var d = locked(id);
        if (!isUnconfirmedDraft(d))
            throw new AppException(FulfillmentErrorCode.DRAFT_NOT_EDITABLE);
        if (!d.getWarehouseCode().equals(request.warehouseCode())) throw invalid();
        eligible(order);
        UUID invoiceId = d.getSalesInvoiceId() != null ? d.getSalesInvoiceId() : sales.invoiceForOrder(order.orderId()).invoiceId();
        var invoice = sales.lockInvoice(invoiceId);
        validateCod(order.orderId(), request.codAmount());
        var details = prepareItems(order, invoice.invoiceId(), invoiceQuantities(invoice, order), request);
        // Validation finishes before replacing lines; the transaction rolls back the complete edit on failure.
        items.deleteAll(items.findByDeliveryIdOrderByDeliveryItemId(id));
        items.flush();
        items.saveAllAndFlush(details);
        d.setSalesInvoiceId(invoiceId);
        d.setRecipientName(request.recipientName());
        d.setRecipientPhone(request.recipientPhone());
        d.setDeliveryAddress(request.deliveryAddress());
        d.setScheduledDate(request.scheduledDate());
        d.setCodAmount(request.codAmount());
        d.setCodRequired(request.codAmount().signum() > 0);
        d.setNote(request.note());
        deliveries.saveAndFlush(d);
        return result(d);
    }

    /**
     * Kiểm tra ngày hẹn, hóa đơn và số lượng còn được xuất, sau đó xuất kho trong cùng giao dịch.
     *
     * @param id mã định danh đợt giao
     * @return kết quả xuất kho hoặc kết quả đã lưu khi cùng người xác nhận gửi lại
     * @throws AppException nếu ngày hẹn, trạng thái, số lượng hoặc điều kiện xuất kho không hợp lệ
     */
    @Transactional
    @Override
    public Result confirm(UUID id) {
        UUID actor = actor();
        UUID orderId = requiredOrder(id);
        var order = sales.lock(orderId);
        var d = locked(id);
        if (d.getConfirmedAt() != null) {
            if (!actor.equals(d.getConfirmedBy())) throw conflict();
            return result(d);
        }
        if (!"DRAFT".equals(d.getDeliveryStatus()) || !"WH_MAIN".equals(d.getWarehouseCode())) throw conflict();
        if (d.getScheduledDate() == null) {
            throw new AppException(FulfillmentErrorCode.SCHEDULED_DATE_REQUIRED);
        }
        if (d.getScheduledDate().isBefore(OffsetDateTime.now())) {
            throw new AppException(FulfillmentErrorCode.SCHEDULED_DATE_IN_PAST);
        }
        eligible(order);
        UUID invoiceId=d.getSalesInvoiceId()!=null?d.getSalesInvoiceId():sales.invoiceForOrder(orderId).invoiceId();
        var invoice=sales.lockInvoice(invoiceId);
        var invoiceQty=invoiceQuantities(invoice,order);
        var invoiceIssued=quantities(deliveries.issuedForInvoice(invoiceId));
        var source = order.lines().stream().collect(java.util.stream.Collectors.toMap(SalesQueryService.Line::orderItemId,l -> l));
        var out = quantities(deliveries.issued(orderId));
        var lines = items.findByDeliveryIdOrderByDeliveryItemId(id).stream()
                .sorted(Comparator.comparing(DeliveryItem::getVariantId).thenComparing(DeliveryItem::getOrderItemId)).toList();
        if (lines.isEmpty() || lines.stream().map(DeliveryItem::getOrderItemId).distinct().count()!=lines.size())
            throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
        for (var l : lines) {
            UUID itemId = l.getOrderItemId();
            var orderLine = source.get(itemId);
            validateSourceQuantity(orderLine, l.getQuantity(), invoiceQty.get(itemId),
                    out.getOrDefault(itemId, BigDecimal.ZERO), invoiceIssued.getOrDefault(itemId, BigDecimal.ZERO));
            if (!orderLine.variantId().equals(l.getVariantId())
                    || (l.getSerialNumbers() != null && !l.getSerialNumbers().isEmpty())) {
                throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
            }
        }
        if (d.getCodAmount().signum()<0 || d.getCodAmount().stripTrailingZeros().scale()>0
                || !Objects.equals(d.getCodRequired(),d.getCodAmount().signum()>0)) throw conflict();
        validateCod(orderId, d.getCodAmount());
        for (var l : lines) {
            checkReservationAvailability(d, l);
            var r = stock.issue(new com.aquasuite.ims.dto.inventory.command.StockDispatchCommand(l.getDeliveryItemId(),id,orderId,l.getOrderItemId(),
                    l.getVariantId(),d.getWarehouseCode(),l.getQuantity(),source.get(l.getOrderItemId()).quantity(),actor));
            if (!r.inventoryId().equals(l.getInventoryId())) throw conflict();
        }
        var now = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
        d.setSalesInvoiceId(invoiceId);
        d.setConfirmedAt(now); d.setConfirmedBy(actor); d.setDispatchDate(now); d.setDeliveryStatus("DISPATCHED");
        deliveries.saveAndFlush(d);
        return result(d);
    }

    /**
     * Hủy bản nháp của đợt giao trước khi xác nhận xuất kho.
     *
     * @param id mã định danh đợt giao
     * @return đợt giao đã hủy
     */
    @Transactional
    @Override
    public Result cancel(UUID id) {
        actor();
        sales.lock(requiredOrder(id));
        var d = locked(id);
        if ("CANCELLED".equals(d.getDeliveryStatus()) && d.getConfirmedAt()==null) return result(d);
        if (!isUnconfirmedDraft(d)) throw conflict();
        d.setDeliveryStatus("CANCELLED"); deliveries.saveAndFlush(d);
        return result(d);
    }

    private UUID actor() {
        var a = iam.getCurrentUser();
        if (a==null || a.id()==null) throw new AppException(CommonErrorCode.UNAUTHORIZED);
        if (a.roles()==null || Collections.disjoint(a.roles(),List.of("ACCOUNTANT","SHOP_OWNER"))) throw new AppException(CommonErrorCode.ACCESS_DENIED);
        return a.id();
    }
    /**
     * Kiểm tra trước lượng giữ và tồn khả dụng để hướng dẫn xử lý khi thiếu hàng. Tầng kho tiếp tục kiểm tra và xuất hàng dưới khóa riêng.
     *
     * @param delivery đợt giao đang xác nhận
     * @param line dòng hàng cần xuất
     */
    private void checkReservationAvailability(Delivery delivery, DeliveryItem line) {
        var inventory = stock.getStockSummary(line.getVariantId())
                .filter(s -> delivery.getWarehouseCode().equals(s.warehouseCode()));
        if (inventory.isEmpty() || inventory.get().reservedQty() == null
                || inventory.get().reservedQty().signum() <= 0 || inventory.get().availableQty() == null) return;
        BigDecimal own = heldForLine(reservations.findByOrder(delivery.getOrderId()),
                line.getOrderItemId(), line.getVariantId(), delivery.getWarehouseCode());
        if (own.add(inventory.get().availableQty().max(BigDecimal.ZERO)).compareTo(line.getQuantity()) < 0)
            throw new AppException(com.aquasuite.ims.exception.fulfillment.FulfillmentErrorCode.RESERVATION_REVIEW_REQUIRED);
    }
    private BigDecimal heldForLine(List<StockReservationService.Reservation> reservations, UUID orderItemId,
                                  UUID variantId, String warehouseCode) {
        return reservations.stream()
                .filter(row -> orderItemId.equals(row.orderItemId())
                        && variantId.equals(row.variantId()) && warehouseCode.equals(row.warehouseCode()))
                .map(StockReservationService.Reservation::heldQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean isUnconfirmedDraft(Delivery delivery) {
        return "DRAFT".equals(delivery.getDeliveryStatus()) && delivery.getConfirmedAt() == null;
    }

    private boolean isEligible(SalesQueryService.Snapshot order) {
        return "PROCESSING".equals(order.status())
                && !"IN_STORE_PICKUP".equalsIgnoreCase(order.fulfillmentMethod())
                && !order.modificationPending()
                && !deliveries.existsByOrderIdAndConfirmedAtIsNullAndDeliveryStatusNotIn(
                        order.orderId(), UNCONFIRMED_STATUSES)
                && !deliveries.existsByOrderIdAndConfirmedAtIsNotNullAndDeliveryStatusIn(
                        order.orderId(), UNCONFIRMED_STATUSES);
    }

    private void eligible(SalesQueryService.Snapshot order) {
        if (!isEligible(order)) throw new AppException(FulfillmentErrorCode.ORDER_NOT_ELIGIBLE);
    }

    private UUID requiredOrder(UUID id) {
        return deliveries.orderId(id).orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND));
    }

    private BigDecimal remainingQuantity(SalesQueryService.Line source, BigDecimal invoiceQuantity,
                                         BigDecimal issuedForOrder, BigDecimal issuedForInvoice) {
        return source.quantity().subtract(issuedForOrder).min(invoiceQuantity.subtract(issuedForInvoice));
    }

    private void validateSourceQuantity(SalesQueryService.Line source, BigDecimal quantity, BigDecimal invoiceQuantity,
                                        BigDecimal issuedForOrder, BigDecimal issuedForInvoice) {
        if (source == null || invoiceQuantity == null || quantity == null || quantity.signum() <= 0
                || quantity.compareTo(remainingQuantity(source, invoiceQuantity, issuedForOrder, issuedForInvoice)) > 0) {
            throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
        }
    }

    private Delivery locked(UUID id) { return deliveries.lockById(id).orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND)); }
    private Result result(Delivery d) { return new Result(d.getDeliveryId(),d.getDeliveryCode(),d.getOrderId(),d.getBatchNo(),d.getDeliveryStatus(),d.getConfirmedAt(),d.getSalesInvoiceId()); }
    /**
     * Kiểm tra hóa đơn đã phát hành và tổng hợp số lượng theo đúng dòng đơn.
     *
     * @param invoice hóa đơn nguồn
     * @param order đơn hàng liên kết với hóa đơn
     * @return số lượng trên hóa đơn theo mã dòng đơn
     */
    private Map<UUID,BigDecimal> invoiceQuantities(SalesQueryService.Invoice invoice,SalesQueryService.Snapshot order) {
        if (!order.orderId().equals(invoice.orderId())
                || !"ISSUED".equals(invoice.status()) || invoice.lines().isEmpty()) throw conflict();
        var source=order.lines().stream().collect(java.util.stream.Collectors.toMap(SalesQueryService.Line::orderItemId,l -> l));
        Map<UUID,BigDecimal> result=new HashMap<>();
        for(var l:invoice.lines()) {
            var original=source.get(l.orderItemId());
            if(original==null || !original.variantId().equals(l.variantId()) || l.quantity()==null || l.quantity().signum()<=0) throw conflict();
            result.merge(l.orderItemId(),l.quantity(),BigDecimal::add);
        }
        return result;
    }
    private boolean same(Delivery d, UUID order, UUID actor, DeliveryIssueRequest r) {
        if (!order.equals(d.getOrderId()) || !actor.equals(d.getCreatedBy()) || !r.warehouseCode().equals(d.getWarehouseCode())
                || !r.recipientName().equals(d.getRecipientName()) || !r.recipientPhone().equals(d.getRecipientPhone())
                || !r.deliveryAddress().equals(d.getDeliveryAddress()) || !Objects.equals(r.note(),d.getNote())
                || r.codAmount().compareTo(d.getCodAmount())!=0 || !Objects.equals(
                        r.scheduledDate()==null?null:r.scheduledDate().toInstant().truncatedTo(ChronoUnit.MICROS),
                        d.getScheduledDate()==null?null:d.getScheduledDate().toInstant())) return false;
        var saved = items.findByDeliveryIdOrderByDeliveryItemId(d.getDeliveryId());
        return saved.size()==r.items().size() && r.items().stream().map(DeliveryIssueRequest.Line::orderItemId).distinct().count()==r.items().size()
                && r.items().stream().allMatch(l -> saved.stream().anyMatch(s -> s.getOrderItemId().equals(l.orderItemId()) && s.getQuantity().compareTo(l.quantity())==0));
    }
    private AppException invalid() { return new AppException(CommonErrorCode.INVALID_REQUEST_PARAM); }
    private AppException conflict() { return new AppException(CommonErrorCode.DATA_INTEGRITY_VIOLATION); }

    private Map<UUID, BigDecimal> quantities(List<DeliveryRepository.IssuedQuantity> rows) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        for (var row : rows) {
            result.put(row.getOrderItemId(), row.getQuantity());
        }
        return result;
    }

    private List<CodService.Commitment> commitments(UUID orderId) {
        return deliveries.commitments(orderId).stream()
                .map(row -> new CodService.Commitment(row.getDeliveryId(), row.getAmount()))
                .toList();
    }
}
