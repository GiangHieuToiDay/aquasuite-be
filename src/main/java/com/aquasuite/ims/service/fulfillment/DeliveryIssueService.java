package com.aquasuite.ims.service.fulfillment;

import com.aquasuite.ims.dto.fulfillment.request.DeliveryIssueRequest;
import com.aquasuite.ims.service.sales.SalesQueryService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface DeliveryIssueService {
    record Candidate(UUID orderItemId, UUID variantId, String sku, String productName,
                            BigDecimal orderedQty, BigDecimal issuedQty, BigDecimal remainingQty,
                            BigDecimal heldQty, BigDecimal availableQty, boolean serialTracking) {
        public BigDecimal getDispatchableQty() {
            return serialTracking ? BigDecimal.ZERO : remainingQty.min(heldQty.add(availableQty.max(BigDecimal.ZERO)));
        }
    }

    record Candidates(UUID orderId, String orderCode, String deliveryAddress, boolean eligible,
                             List<Candidate> items, UUID salesInvoiceId, String invoiceCode, BigDecimal maxCodAmount) {}

    record Result(UUID deliveryId, String deliveryCode, UUID orderId, Integer batchNo,
                         String deliveryStatus, OffsetDateTime confirmedAt, UUID salesInvoiceId) {}

    enum DraftSource { ORDER, INVOICE }

    List<SalesQueryService.InvoiceSummary> issuedInvoices(UUID orderId);

    Candidates candidates(UUID orderId);

    Candidates invoiceCandidates(UUID invoiceId);

    Result create(UUID sourceId, DraftSource source, DeliveryIssueRequest request);

    Result update(UUID id, DeliveryIssueRequest request);

    Result confirm(UUID id);

    Result cancel(UUID id);
}
