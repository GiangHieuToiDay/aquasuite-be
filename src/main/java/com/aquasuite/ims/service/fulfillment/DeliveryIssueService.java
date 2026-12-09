package com.aquasuite.ims.service.fulfillment;
import com.aquasuite.ims.repository.fulfillment.store.DeliveryIssueStore;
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
public class DeliveryIssueService {
    private final SalesQueryService sales;
    private final InventoryService stock;
    private final StockReservationService reservations;
    private final CatalogLookupService catalog;
    private final CodService finance;
    private final IamQueryService iam;
    private final DeliveryRepository deliveries;
    private final DeliveryItemRepository items;
    private final DeliveryIssueStore store;

    public record Candidate(UUID orderItemId, UUID variantId, String sku, String productName,
                            BigDecimal orderedQty, BigDecimal issuedQty, BigDecimal remainingQty,
                            BigDecimal heldQty, BigDecimal availableQty, boolean serialTracking) {
        public BigDecimal getDispatchableQty() {
            return serialTracking ? BigDecimal.ZERO : remainingQty.min(heldQty.add(availableQty.max(BigDecimal.ZERO)));
        }
    }
    public record Candidates(UUID orderId, String orderCode, String deliveryAddress, boolean eligible,
                             List<Candidate> items, UUID salesInvoiceId, String invoiceCode, BigDecimal maxCodAmount) {}
    public record Result(UUID deliveryId, String deliveryCode, UUID orderId, Integer batchNo,
                         String deliveryStatus, OffsetDateTime confirmedAt, UUID salesInvoiceId) {}

    /**
     * Liệt kê hóa đơn đã phát hành để chọn nguồn lập đợt giao.
     *
     * @param orderId mã định danh đơn hàng
     * @return danh sách hóa đơn đã phát hành
     */
    @Transactional(readOnly = true)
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
        var invoiceIssued=store.issuedForInvoice(invoice.invoiceId());
        var issued = store.issued(orderId);
        var held = reservations.findByOrder(orderId);
        var lines = order.lines().stream().filter(l -> invoiceQty.containsKey(l.orderItemId())).map(l -> {
            BigDecimal out = issued.getOrDefault(l.orderItemId(),BigDecimal.ZERO);
            var sku = catalog.getSkuSummary(l.variantId()).orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND));
            var inv = stock.getStockSummary(l.variantId());
            BigDecimal own = held.stream().filter(r -> r.orderItemId().equals(l.orderItemId())
                    && l.variantId().equals(r.variantId()) && "WH_MAIN".equals(r.warehouseCode())).map(StockReservationService.Reservation::heldQty)
                    .reduce(BigDecimal.ZERO,BigDecimal::add);
            return new Candidate(l.orderItemId(),l.variantId(),l.sku(),l.productName(),l.quantity(),out,
                    l.quantity().subtract(out).min(invoiceQty.get(l.orderItemId())
                            .subtract(invoiceIssued.getOrDefault(l.orderItemId(),BigDecimal.ZERO))).max(BigDecimal.ZERO),own,
                    inv.filter(i -> "WH_MAIN".equals(i.warehouseCode())).map(i -> i.availableQty()).orElse(BigDecimal.ZERO),
                    Boolean.TRUE.equals(sku.serialTracking()));
        }).toList();
        return new Candidates(orderId,order.orderCode(),order.deliveryAddress(),
                "PROCESSING".equals(order.status()) && !"IN_STORE_PICKUP".equalsIgnoreCase(order.fulfillmentMethod())
                        && !order.modificationPending()
                        && !store.hasAmbiguousLegacy(orderId),lines,invoice.invoiceId(),invoice.invoiceCode(),finance.available(orderId,store.commitments(orderId)));
    }

    /**
     * Xác định hóa đơn nguồn theo đơn và lập đợt giao nháp.
     *
     * @param orderId mã định danh đơn hàng
     * @param request thông tin người nhận, lịch hẹn và các dòng giao
     * @return đợt giao nháp đã lưu
     */
    @Transactional
    public Result create(UUID orderId, DeliveryIssueRequest request) {
        actor();
        return createForInvoice(sales.invoiceForOrder(orderId).invoiceId(),orderId,request);
    }

    /**
     * Lập đợt giao nháp từ hóa đơn được chọn.
     *
     * @param invoiceId mã định danh hóa đơn nguồn
     * @param request thông tin người nhận, lịch hẹn và các dòng giao
     * @return đợt giao nháp đã lưu
     */
    @Transactional
    public Result createFromInvoice(UUID invoiceId, DeliveryIssueRequest request) {
        actor();
        return createForInvoice(invoiceId,sales.invoice(invoiceId).orderId(),request);
    }

    /**
     * Khóa yêu cầu tạo đợt, kiểm tra nguồn và lưu đợt nháp cùng các dòng hàng.
     *
     * @param invoiceId mã định danh hóa đơn nguồn
     * @param orderId mã định danh đơn hàng của hóa đơn
     * @param request dữ liệu đợt giao, gồm mã đợt dùng để nhận diện yêu cầu gửi lại
     * @return đợt vừa tạo hoặc kết quả đã lưu của cùng yêu cầu
     */
    private Result createForInvoice(UUID invoiceId, UUID orderId, DeliveryIssueRequest request) {
        UUID actor = actor();
        store.lockRequest(request.deliveryId());
        var order = sales.lock(orderId);
        var invoice=sales.lockInvoice(invoiceId);
        invoiceQuantities(invoice,order);
        var prior = deliveries.findById(request.deliveryId());
        if (prior.isPresent()) {
            if (!invoiceId.equals(prior.get().getSalesInvoiceId()) || !same(prior.get(),orderId,actor,request)) throw conflict();
            return result(prior.get());
        }
        eligible(order);
        validateCod(orderId, request.codAmount());
        List<DeliveryItem> details = prepareItems(order, invoice, request);
        var d = Delivery.builder().deliveryId(request.deliveryId()).deliveryCode("DL-"+request.deliveryId())
                .orderId(orderId).salesInvoiceId(invoiceId).warehouseCode(request.warehouseCode()).batchNo(store.nextBatch(orderId))
                .recipientName(request.recipientName()).recipientPhone(request.recipientPhone())
                .deliveryAddress(request.deliveryAddress()).scheduledDate(request.scheduledDate())
                .codAmount(request.codAmount()).codRequired(request.codAmount().signum()>0)
                .note(request.note()).createdBy(actor).build();
        deliveries.saveAndFlush(d);
        items.saveAllAndFlush(details);
        return result(d);
    }

    private List<DeliveryItem> prepareItems(SalesQueryService.Snapshot order, SalesQueryService.Invoice invoice,
                                            DeliveryIssueRequest request) {
        UUID orderId = order.orderId();
        var invoiceQty = invoiceQuantities(invoice, order);
        var invoiceIssued = store.issuedForInvoice(invoice.invoiceId());
        if (request.items().stream().map(DeliveryIssueRequest.Line::orderItemId).distinct().count() != request.items().size()) throw invalid();
        var ordered = order.lines().stream().collect(java.util.stream.Collectors.toMap(SalesQueryService.Line::orderItemId,l -> l));
        var out = store.issued(orderId);
        List<DeliveryItem> details = new ArrayList<>();
        for (var l : request.items()) {
            if (l.quantity() == null || l.quantity().signum() <= 0) {
                throw invalid();
            }
            var source = ordered.get(l.orderItemId());
            if (!invoiceQty.containsKey(l.orderItemId()) || l.quantity().compareTo(invoiceQty.get(l.orderItemId())
                    .subtract(invoiceIssued.getOrDefault(l.orderItemId(),BigDecimal.ZERO)))>0) throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
            if (source == null || l.quantity().compareTo(source.quantity().subtract(out.getOrDefault(l.orderItemId(),BigDecimal.ZERO))) > 0) throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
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
        if (amount.compareTo(finance.available(orderId, store.commitments(orderId))) > 0)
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
    public Result update(UUID id, DeliveryIssueRequest request) {
        actor();
        if (!id.equals(request.deliveryId())) throw invalid();
        var order = sales.lock(requiredOrder(id));
        var d = locked(id);
        if (!"DRAFT".equals(d.getDeliveryStatus()) || d.getConfirmedAt() != null)
            throw new AppException(FulfillmentErrorCode.DRAFT_NOT_EDITABLE);
        if (!d.getWarehouseCode().equals(request.warehouseCode())) throw invalid();
        eligible(order);
        UUID invoiceId = d.getSalesInvoiceId() != null ? d.getSalesInvoiceId() : sales.invoiceForOrder(order.orderId()).invoiceId();
        var invoice = sales.lockInvoice(invoiceId);
        validateCod(order.orderId(), request.codAmount());
        var details = prepareItems(order, invoice, request);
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
        var invoiceIssued=store.issuedForInvoice(invoiceId);
        var source = order.lines().stream().collect(java.util.stream.Collectors.toMap(SalesQueryService.Line::orderItemId,l -> l));
        var out = store.issued(orderId);
        var lines = items.findByDeliveryIdOrderByDeliveryItemId(id).stream()
                .sorted(Comparator.comparing(DeliveryItem::getVariantId).thenComparing(DeliveryItem::getOrderItemId)).toList();
        if (lines.isEmpty() || lines.stream().map(DeliveryItem::getOrderItemId).distinct().count()!=lines.size())
            throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
        for (var l : lines) {
            if (!invoiceQty.containsKey(l.getOrderItemId()) || l.getQuantity().compareTo(invoiceQty.get(l.getOrderItemId())
                    .subtract(invoiceIssued.getOrDefault(l.getOrderItemId(),BigDecimal.ZERO)))>0)
                throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
            var s = source.get(l.getOrderItemId());
            if (s==null || !s.variantId().equals(l.getVariantId()) || l.getQuantity().signum()<=0
                    || l.getQuantity().compareTo(s.quantity().subtract(out.getOrDefault(l.getOrderItemId(),BigDecimal.ZERO)))>0
                    || (l.getSerialNumbers()!=null && !l.getSerialNumbers().isEmpty()))
                throw new AppException(FulfillmentErrorCode.INVALID_SOURCE_QUANTITY);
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
    public Result cancel(UUID id) {
        actor();
        sales.lock(requiredOrder(id));
        var d = locked(id);
        if ("CANCELLED".equals(d.getDeliveryStatus()) && d.getConfirmedAt()==null) return result(d);
        if (!"DRAFT".equals(d.getDeliveryStatus()) || d.getConfirmedAt()!=null) throw conflict();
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
        BigDecimal own = reservations.findByOrder(delivery.getOrderId()).stream()
                .filter(r -> line.getOrderItemId().equals(r.orderItemId())
                        && line.getVariantId().equals(r.variantId())
                        && delivery.getWarehouseCode().equals(r.warehouseCode()))
                .map(StockReservationService.Reservation::heldQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (own.add(inventory.get().availableQty().max(BigDecimal.ZERO)).compareTo(line.getQuantity()) < 0)
            throw new AppException(com.aquasuite.ims.exception.fulfillment.FulfillmentErrorCode.RESERVATION_REVIEW_REQUIRED);
    }
    private void eligible(SalesQueryService.Snapshot o) {
        if (!"PROCESSING".equals(o.status()) || "IN_STORE_PICKUP".equalsIgnoreCase(o.fulfillmentMethod())
                || o.modificationPending() || store.hasAmbiguousLegacy(o.orderId()))
            throw new AppException(FulfillmentErrorCode.ORDER_NOT_ELIGIBLE);
    }
    private UUID requiredOrder(UUID id) {
        UUID result = store.orderId(id);
        if (result==null) throw new AppException(CommonErrorCode.RESOURCE_NOT_FOUND);
        return result;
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
}
