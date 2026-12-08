package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.common.ApiResponse;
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
import com.aquasuite.ims.enums.purchasing.RfqStatus;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.service.purchasing.QuotationRequestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/purchasing/rfqs")
@PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
@RequiredArgsConstructor
public class QuotationRequestController {

    private final QuotationRequestService rfqService;

    @GetMapping("/suppliers")
    public ResponseEntity<ApiResponse<List<SupplierOptionResponse>>> getActiveSuppliers() {
        return ResponseEntity.ok(ApiResponse.ok(rfqService.getActiveSuppliers()));
    }

    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<List<CatalogCategorySummaryDto>>> getActiveCategories() {
        return ResponseEntity.ok(ApiResponse.ok(rfqService.getActiveCategories()));
    }

    @GetMapping("/replenishment-candidates")
    public ResponseEntity<ApiResponse<PageResponse<ReplenishmentCandidateResponse>>> getReplenishmentCandidates(
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "ALL") StockConditionFilter stockCondition,
            @RequestParam(required = false) BigDecimal thresholdQty,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean includeUnlinkedSkus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        ReplenishmentCandidateFilterRequest filter = ReplenishmentCandidateFilterRequest.builder()
                .supplierId(supplierId)
                .categoryId(categoryId)
                .stockCondition(stockCondition)
                .thresholdQty(thresholdQty)
                .keyword(keyword)
                .includeUnlinkedSkus(includeUnlinkedSkus)
                .page(page)
                .size(size)
                .build();
        return ResponseEntity.ok(ApiResponse.ok(rfqService.getReplenishmentCandidates(filter)));
    }

    @GetMapping("/replenishment-candidates/ids")
    public ResponseEntity<ApiResponse<List<UUID>>> getReplenishmentCandidateIds(
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "ALL") StockConditionFilter stockCondition,
            @RequestParam(required = false) BigDecimal thresholdQty,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean includeUnlinkedSkus) {
        ReplenishmentCandidateFilterRequest filter = ReplenishmentCandidateFilterRequest.builder()
                .supplierId(supplierId)
                .categoryId(categoryId)
                .stockCondition(stockCondition)
                .thresholdQty(thresholdQty)
                .keyword(keyword)
                .includeUnlinkedSkus(includeUnlinkedSkus)
                .build();
        return ResponseEntity.ok(ApiResponse.ok(rfqService.getReplenishmentCandidateIds(filter)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<RfqListItemResponse>>> listRfqs(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) RfqStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        RfqFilterRequest filter = RfqFilterRequest.builder()
                .search(search)
                .supplierId(supplierId)
                .status(status)
                .page(page)
                .size(size)
                .build();
        return ResponseEntity.ok(ApiResponse.ok(rfqService.listRfqs(filter)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<RfqResponse>> getDetail(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(rfqService.getRfqDetail(id)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RfqResponse>> createRfq(@Valid @RequestBody CreateRfqRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(rfqService.createRfq(request), "Tạo yêu cầu báo giá thành công"));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<RfqResponse>> updateRfq(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateRfqRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(rfqService.updateRfq(id, request), "Cập nhật yêu cầu báo giá thành công"));
    }

    @PostMapping("/{id}/mark-sent")
    public ResponseEntity<ApiResponse<RfqResponse>> markSent(
            @PathVariable UUID id,
            @RequestBody(required = false) MarkRfqSentRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(rfqService.markSent(id, request), "Đã đánh dấu gửi yêu cầu báo giá"));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ResponseEntity<ApiResponse<RfqResponse>> closeRfq(
            @PathVariable UUID id,
            @RequestBody(required = false) CloseOrCancelRfqRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(rfqService.closeRfq(id, request), "Đã đóng yêu cầu báo giá"));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ResponseEntity<ApiResponse<RfqResponse>> cancelRfq(
            @PathVariable UUID id,
            @RequestBody(required = false) CloseOrCancelRfqRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(rfqService.cancelRfq(id, request), "Đã hủy yêu cầu báo giá"));
    }
}
