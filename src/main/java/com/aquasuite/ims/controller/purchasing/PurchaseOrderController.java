package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.dto.purchasing.request.RestockRequest;
import com.aquasuite.ims.dto.purchasing.response.RestockPreview;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CancelPurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.ClosePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.CreatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.PurchaseOrderFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.ReplenishmentCandidateFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.response.LowStockSuggestionResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierItemOptionResponse;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.service.purchasing.PurchaseOrderService;
import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.common.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping({"/api/v1/purchasing/purchase-orders", "/api/v1/purchase-orders"})
@PreAuthorize("hasRole('SHOP_OWNER')")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    @PostMapping("/restock-preview")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ApiResponse<RestockPreview> preview(@Valid @RequestBody RestockRequest request) {
        return ApiResponse.ok(purchaseOrderService.preview(request), "Đề xuất đơn mua hàng");
    }

    @PostMapping("/batch")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<List<PurchaseOrderResponse>>> createBatch(
            @RequestHeader(value = "Idempotency-Key", required = false) UUID key, @Valid @RequestBody RestockRequest.Batch request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(purchaseOrderService.createBatch(key, request), "Đã tạo đơn mua nháp"));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> createDraft(
            @Valid @RequestBody CreatePurchaseOrderRequest request) {
        log.info("API: Create draft purchase order for supplier {}", request.getSupplierId());
        PurchaseOrderResponse response = purchaseOrderService.createDraft(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(response, "Tạo đơn mua hàng nháp thành công"));
    }

    /**
     * 2. Xem chi tiết đơn mua hàng
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> getDetail(@PathVariable UUID id) {
        log.info("API: Get purchase order detail: {}", id);
        PurchaseOrderResponse response = purchaseOrderService.getDetail(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy chi tiết đơn mua hàng thành công"));
    }

    /**
     * 3. Sửa đơn mua hàng nháp (nhập đơn giá, ngày giao dự kiến, điều khoản note)
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> updateDraft(
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePurchaseOrderRequest request) {
        log.info("API: Update draft purchase order: {}", id);
        PurchaseOrderResponse response = purchaseOrderService.updateDraft(id, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Cập nhật đơn mua hàng nháp thành công"));
    }

    /**
     * 4. Danh sách và bộ lọc đơn mua hàng
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<PageResponse<PurchaseOrderListItemResponse>>> listPurchaseOrders(
            @Valid PurchaseOrderFilterRequest filter) {
        log.info("API: List purchase orders with filter: {}", filter);
        PageResponse<PurchaseOrderListItemResponse> response = purchaseOrderService.listPurchaseOrders(filter);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy danh sách đơn mua hàng thành công"));
    }

    /**
     * 5. Xác nhận đơn mua hàng (DRAFT -> CONFIRMED, khóa danh sách hàng, yêu cầu đủ đơn giá)
     */
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT')")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> confirmPurchaseOrder(@PathVariable UUID id,
            @Valid @RequestBody(required = false) RestockRequest.Confirmation approval) {
        log.info("API: Confirm purchase order: {}", id);
        PurchaseOrderResponse response = purchaseOrderService.confirmPurchaseOrder(id,
                approval == null ? List.of() : approval.approvedProductIds());
        return ResponseEntity.ok(ApiResponse.ok(response, "Xác nhận đơn mua hàng thành công"));
    }

    /**
     * 6. Hủy đơn mua hàng (DRAFT hoặc CONFIRMED khi chưa có phiếu nhập)
     */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> cancelPurchaseOrder(
            @PathVariable UUID id,
            @Valid @RequestBody CancelPurchaseOrderRequest request) {
        log.info("API: Cancel purchase order: {}", id);
        PurchaseOrderResponse response = purchaseOrderService.cancelPurchaseOrder(id, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy đơn mua hàng thành công"));
    }

    /**
     * 7. Đóng đơn mua hàng nhận thiếu (PARTIALLY_RECEIVED -> COMPLETED khi NCC không giao tiếp)
     */
    @PostMapping("/{id}/close")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> closePurchaseOrder(
            @PathVariable UUID id,
            @Valid @RequestBody ClosePurchaseOrderRequest request) {
        log.info("API: Close purchase order: {}", id);
        PurchaseOrderResponse response = purchaseOrderService.closePurchaseOrder(id, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Đóng đơn mua hàng thành công"));
    }

    /**
     * 8. Xuất file PDF đơn mua hàng
     */
    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<byte[]> exportPdf(@PathVariable UUID id) {
        log.info("API: Export purchase order PDF: {}", id);
        byte[] pdfBytes = purchaseOrderService.exportPdf(id);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("inline", "PO-" + id + ".pdf");
        headers.setContentLength(pdfBytes.length);

        return new ResponseEntity<>(pdfBytes, headers, HttpStatus.OK);
    }

    /**
     * 9. Gợi ý hàng sắp hết cho nhà cung cấp (nút Auto-Fill)
     */
    @GetMapping("/low-stock-suggestions")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<List<LowStockSuggestionResponse>>> getLowStockSuggestions(
            @RequestParam UUID supplierId) {
        log.info("API: Get low stock suggestions for supplier: {}", supplierId);
        List<LowStockSuggestionResponse> response = purchaseOrderService.getLowStockSuggestions(supplierId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy danh sách gợi ý hàng sắp hết thành công"));
    }

    /**
     * 9b. Khởi tạo dữ liệu điền sẵn (auto-fill) khi điều hướng từ Tra cứu tồn kho (UC-16.1) sang Tạo PO
     * theo một hoặc nhiều SKU (variantIds).
     */
    @GetMapping("/restock-prefill")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<PurchaseOrderRestockPrefillResponse>> getRestockPrefill(
            @RequestParam List<UUID> variantIds) {
        log.info("API: Get PO restock prefill for {} variant(s)", variantIds != null ? variantIds.size() : 0);
        PurchaseOrderRestockPrefillResponse response = purchaseOrderService.getRestockPrefill(variantIds);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy dữ liệu khởi tạo đơn mua hàng thành công"));
    }

    /**
     * 9c. Lọc danh sách ứng viên cần bổ sung tồn kho để chọn hàng loạt tạo PO / hỏi giá NCC
     */
    @GetMapping("/replenishment-candidates")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<PageResponse<ReplenishmentCandidateResponse>>> getReplenishmentCandidates(
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "LOW_STOCK") StockConditionFilter stockCondition,
            @RequestParam(required = false) BigDecimal thresholdQty,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean includeUnlinkedSkus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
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
        return ResponseEntity.ok(ApiResponse.ok(
                purchaseOrderService.getReplenishmentCandidates(filter),
                "Lấy danh sách sản phẩm cần nhập hàng thành công"));
    }

    /**
     * 9d. Danh sách danh mục sản phẩm phục vụ bộ lọc chọn hàng loạt
     */
    @GetMapping("/replenishment-categories")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<List<CatalogCategorySummaryDto>>> getReplenishmentCategories() {
        return ResponseEntity.ok(ApiResponse.ok(purchaseOrderService.getReplenishmentCategories()));
    }

    /**
     * 10. Danh sách SKU của nhà cung cấp hoặc toàn bộ để thêm dòng hàng (hỗ trợ lọc keyword theo mã/tên)
     */
    @GetMapping("/supplier-items")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT','SALES_STAFF')")
    public ResponseEntity<ApiResponse<List<SupplierItemOptionResponse>>> getSupplierItems(
            @RequestParam UUID supplierId,
            @RequestParam(defaultValue = "false") boolean all,
            @RequestParam(required = false) String keyword) {
        log.info("API: Get supplier items for supplier: {}, all={}, keyword={}", supplierId, all, keyword);
        List<SupplierItemOptionResponse> response = purchaseOrderService.getSupplierItems(supplierId, all, keyword);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy danh sách sản phẩm thành công"));
    }

    /**
     * 11. Danh sách nhà cung cấp đang hoạt động
     */
    @GetMapping("/suppliers")
    @PreAuthorize("hasAnyRole('SHOP_OWNER', 'ACCOUNTANT', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<List<com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse>>> getActiveSuppliers() {
        log.info("API: Get active suppliers list");
        List<com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse> response = purchaseOrderService.getActiveSuppliers();
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy danh sách nhà cung cấp thành công"));
    }
}
