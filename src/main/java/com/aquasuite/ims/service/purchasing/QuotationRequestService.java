package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CloseOrCancelRfqRequest;
import com.aquasuite.ims.dto.purchasing.request.CreateRfqRequest;
import com.aquasuite.ims.dto.purchasing.request.MarkRfqSentRequest;
import com.aquasuite.ims.dto.purchasing.request.ReplenishmentCandidateFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.RfqFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateRfqRequest;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.dto.purchasing.response.RfqListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.RfqResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse;

import java.util.List;
import java.util.UUID;

public interface QuotationRequestService {

    List<SupplierOptionResponse> getActiveSuppliers();

    List<CatalogCategorySummaryDto> getActiveCategories();

    PageResponse<ReplenishmentCandidateResponse> getReplenishmentCandidates(ReplenishmentCandidateFilterRequest filter);

    List<UUID> getReplenishmentCandidateIds(ReplenishmentCandidateFilterRequest filter);

    RfqResponse createRfq(CreateRfqRequest request);

    RfqResponse updateRfq(UUID rfqId, UpdateRfqRequest request);

    RfqResponse getRfqDetail(UUID rfqId);

    PageResponse<RfqListItemResponse> listRfqs(RfqFilterRequest filter);

    RfqResponse markSent(UUID rfqId, MarkRfqSentRequest request);

    RfqResponse closeRfq(UUID rfqId, CloseOrCancelRfqRequest request);

    RfqResponse cancelRfq(UUID rfqId, CloseOrCancelRfqRequest request);

    /** Tự động chuyển SENT -> QUOTED khi một báo giá gắn với RFQ được kích hoạt ACTIVE (PR 4). */
    void markQuotedIfSent(UUID rfqId);

    /** Tự động chuyển QUOTED/SENT -> CLOSED khi PO tạo từ báo giá của RFQ được Confirm (PR 5). */
    void closeWhenPoConfirmed(UUID rfqId);
}
