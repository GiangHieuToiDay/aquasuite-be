package com.aquasuite.ims.controller.inventory;

import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.dto.inventory.request.CreateStockCountRequest;
import com.aquasuite.ims.dto.inventory.request.StockCountExportRequest;
import com.aquasuite.ims.dto.inventory.response.StockCountResponse;
import com.aquasuite.ims.service.inventory.StockCountService;
import com.aquasuite.ims.service.inventory.StockCountExportService;
import com.aquasuite.ims.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory/stock-counts")
@RequiredArgsConstructor
public class StockCountController {

    private final StockCountService stockCountService;
    private final StockCountExportService stockCountExportService;
    private final IamQueryService iamApi;

    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<byte[]> export(@Valid @ModelAttribute StockCountExportRequest request) {
        var result = stockCountExportService.export(request, iamApi.getCurrentUserId());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(result.filename()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(result.content());
    }

    /**
     * Tạo phiếu kiểm kê kho dạng nháp (DRAFT)
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<StockCountResponse>> createDraftStockCount(
            @Valid @RequestBody CreateStockCountRequest request) {
        UUID actorUserId = iamApi.getCurrentUserId();
        StockCountResponse response = stockCountService.createDraftStockCount(request, actorUserId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Tạo phiếu kiểm kho thành công"));
    }

    /**
     * Duyệt phiếu kiểm kê và tự động cân bằng tồn kho
     */
    @PostMapping("/{stockCountId}/approve")
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<StockCountResponse>> approveStockCount(
            @PathVariable UUID stockCountId) {
        UUID approverUserId = iamApi.getCurrentUserId();
        StockCountResponse response = stockCountService.approveStockCount(stockCountId, approverUserId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Duyệt phiếu kiểm kê và cân bằng kho thành công"));
    }

    /**
     * Hủy phiếu kiểm kê
     */
    @PostMapping("/{stockCountId}/cancel")
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<StockCountResponse>> cancelStockCount(
            @PathVariable UUID stockCountId) {
        StockCountResponse response = stockCountService.cancelStockCount(stockCountId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy phiếu kiểm kê thành công"));
    }

    /**
     * Xem chi tiết phiếu kiểm kê kèm danh sách từng SKU
     */
    @GetMapping("/{stockCountId}")
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<StockCountResponse>> getStockCountDetail(
            @PathVariable UUID stockCountId) {
        StockCountResponse response = stockCountService.getStockCountDetail(stockCountId);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Danh sách phiếu kiểm kê phân trang
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('SHOP_OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiResponse<Page<StockCountResponse>>> listStockCounts(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<StockCountResponse> page = stockCountService.listStockCounts(pageable);
        return ResponseEntity.ok(ApiResponse.ok(page));
    }
}
