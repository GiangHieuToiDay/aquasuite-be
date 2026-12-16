package com.aquasuite.ims.controller.sales;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.sales.request.AdjustOrReplaceEInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.CreateDraftInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.CreateNotice04SsRequest;
import com.aquasuite.ims.dto.sales.request.IssueElectronicInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.UpdateSalesInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.LinkElectronicInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.SendElectronicInvoiceEmailRequest;
import com.aquasuite.ims.dto.sales.response.EInvoiceComplianceHistoryResponse;
import com.aquasuite.ims.dto.sales.response.EInvoiceErrorNoticeResponse;
import com.aquasuite.ims.dto.sales.response.EInvoiceIntegrationLogResponse;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceListItemResponse;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceResponse;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceStatsResponse;
import com.aquasuite.ims.service.sales.ElectronicInvoiceComplianceService;
import com.aquasuite.ims.service.sales.SalesInvoiceService;
import com.aquasuite.ims.util.PageableUtils;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * REST Controller quản lý Hóa đơn bán hàng (DRAFT -> ISSUED / CANCELLED) gắn với đơn hàng.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/sales")
public class SalesInvoiceController {

    private static final Set<String> ALLOWED_INVOICE_SORTS = Set.of(
            "createdAt", "issueDate", "issuedAt", "signedAt", "totalAmount", "invoiceCode", "status");

    private final SalesInvoiceService salesInvoiceService;
    private final ElectronicInvoiceComplianceService electronicInvoiceComplianceService;

    @Autowired
    public SalesInvoiceController(
            SalesInvoiceService salesInvoiceService,
            @Autowired(required = false) ElectronicInvoiceComplianceService electronicInvoiceComplianceService) {
        this.salesInvoiceService = salesInvoiceService;
        this.electronicInvoiceComplianceService = electronicInvoiceComplianceService;
    }

    public SalesInvoiceController(SalesInvoiceService salesInvoiceService) {
        this(salesInvoiceService, null);
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<PageResponse<SalesInvoiceListItemResponse>>> searchInvoices(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String eInvoiceStatus,
            @RequestParam(required = false) String invoiceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "DESC") String direction
    ) {
        Pageable pageable = PageableUtils.createPageable(
                page, size, sortBy, direction, ALLOWED_INVOICE_SORTS, "createdAt", Sort.Direction.DESC);
        return ResponseEntity.ok(ApiResponse.ok(
                salesInvoiceService.searchInvoices(keyword, status, eInvoiceStatus, invoiceType, pageable)));
    }

    @GetMapping("/invoices/stats")
    @PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<SalesInvoiceStatsResponse>> getInvoiceStats() {
        return ResponseEntity.ok(ApiResponse.ok(salesInvoiceService.getInvoiceStats()));
    }

    @GetMapping("/orders/{orderId}/invoices")
    @PreAuthorize("hasAnyRole('SALES_STAFF', 'SHOP_OWNER', 'ACCOUNTANT', 'SHIPPER')")
    public ResponseEntity<ApiResponse<List<SalesInvoiceResponse>>> getOrderInvoices(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(salesInvoiceService.getInvoicesByOrderId(orderId)));
    }

    @PostMapping("/orders/{orderId}/invoices")
    @PreAuthorize("hasAnyRole('SALES_STAFF', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<SalesInvoiceResponse>> createDraftInvoice(
            @PathVariable UUID orderId,
            @Valid @RequestBody CreateDraftInvoiceRequest request
    ) {
        log.info("API: Create DRAFT invoice batch for orderId={}", orderId);
        SalesInvoiceResponse created = salesInvoiceService.createDraftInvoice(orderId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, "Tạo hóa đơn nháp cho đợt giao mới thành công."));
    }

    @GetMapping("/invoices/{invoiceId}")
    @PreAuthorize("hasAnyRole('SALES_STAFF', 'SHOP_OWNER', 'ACCOUNTANT', 'SHIPPER')")
    public ResponseEntity<ApiResponse<SalesInvoiceResponse>> getInvoiceDetail(
            @PathVariable UUID invoiceId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(salesInvoiceService.getInvoiceDetail(invoiceId)));
    }

    @PutMapping("/invoices/{invoiceId}")
    @PreAuthorize("hasAnyRole('SALES_STAFF', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<SalesInvoiceResponse>> updateDraftInvoice(
            @PathVariable UUID invoiceId,
            @Valid @RequestBody UpdateSalesInvoiceRequest request
    ) {
        log.info("API: Update DRAFT invoiceId={}", invoiceId);
        SalesInvoiceResponse updated = salesInvoiceService.updateDraftInvoice(invoiceId, request);
        return ResponseEntity.ok(ApiResponse.ok(updated, "Cập nhật hóa đơn nháp thành công."));
    }

    @PostMapping("/invoices/{invoiceId}/issue")
    @PreAuthorize("hasAnyRole('SALES_STAFF', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<SalesInvoiceResponse>> issueInvoice(
            @PathVariable UUID invoiceId
    ) {
        log.info("API: Issue invoiceId={}", invoiceId);
        SalesInvoiceResponse issued = salesInvoiceService.issueInvoice(invoiceId);
        return ResponseEntity.ok(ApiResponse.ok(issued, "Chốt và phát hành hóa đơn thành công."));
    }

    @PostMapping("/invoices/{invoiceId}/electronic-integration")
    @PreAuthorize("hasRole('ACCOUNTANT')")
    public ResponseEntity<ApiResponse<SalesInvoiceResponse>> linkElectronicInvoice(
            @PathVariable UUID invoiceId,
            @Valid @RequestBody LinkElectronicInvoiceRequest request
    ) {
        SalesInvoiceResponse linked = salesInvoiceService.linkElectronicInvoice(invoiceId, request);
        return ResponseEntity.ok(ApiResponse.ok(linked, "Đã liên kết hóa đơn điện tử và đối soát khoản thu tự động."));
    }

    @DeleteMapping("/invoices/{invoiceId}")
    @PreAuthorize("hasAnyRole('SALES_STAFF', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<Void>> cancelDraftInvoice(
            @PathVariable UUID invoiceId
    ) {
        log.info("API: Cancel DRAFT invoiceId={}", invoiceId);
        salesInvoiceService.cancelDraftInvoice(invoiceId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã hủy hóa đơn nháp thành công."));
    }

    // =========================================================================
    // UC-28: Electronic Invoice Provider Adapter, 04/SS-HĐĐT & Decree 70/2025
    // =========================================================================

    @PostMapping("/invoices/{invoiceId}/einvoice/issue")
    @PreAuthorize("hasRole('ACCOUNTANT')")
    public ResponseEntity<ApiResponse<SalesInvoiceResponse>> issueElectronicInvoice(
            @PathVariable UUID invoiceId,
            @Valid @RequestBody(required = false) IssueElectronicInvoiceRequest request
    ) {
        log.info("API: Issue electronic invoice via provider adapter for invoiceId={}", invoiceId);
        SalesInvoiceResponse issued = requireComplianceService().issueElectronicInvoice(invoiceId, request);
        return ResponseEntity.ok(ApiResponse.ok(issued, "Phát hành hóa đơn điện tử thành công."));
    }

    @PostMapping("/invoices/{invoiceId}/einvoice/send-email")
    @PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<EInvoiceIntegrationLogResponse>> sendElectronicInvoiceEmail(
            @PathVariable UUID invoiceId,
            @Valid @RequestBody(required = false) SendElectronicInvoiceEmailRequest request
    ) {
        log.info("API: Send electronic invoice email for invoiceId={}", invoiceId);
        EInvoiceIntegrationLogResponse result = requireComplianceService().sendElectronicInvoiceEmail(invoiceId, request);
        return ResponseEntity.ok(ApiResponse.ok(result, "Đã gửi thông tin hóa đơn điện tử qua email cho khách hàng."));
    }

    @PostMapping("/invoices/{invoiceId}/einvoice/notice-04ss")
    @PreAuthorize("hasRole('ACCOUNTANT')")
    public ResponseEntity<ApiResponse<EInvoiceErrorNoticeResponse>> submitNotice04Ss(
            @PathVariable UUID invoiceId,
            @Valid @RequestBody CreateNotice04SsRequest request
    ) {
        log.info("API: Submit 04/SS-HDDT error notice for invoiceId={}", invoiceId);
        EInvoiceErrorNoticeResponse notice = requireComplianceService().submitNotice04Ss(invoiceId, request);
        return ResponseEntity.ok(ApiResponse.ok(notice, "Đã lập và gửi Thông báo hóa đơn điện tử có sai sót (Mẫu 04/SS-HĐĐT)."));
    }

    @PostMapping("/invoices/{invoiceId}/einvoice/adjust-or-replace")
    @PreAuthorize("hasRole('ACCOUNTANT')")
    public ResponseEntity<ApiResponse<EInvoiceErrorNoticeResponse>> adjustOrReplaceEInvoice(
            @PathVariable UUID invoiceId,
            @Valid @RequestBody AdjustOrReplaceEInvoiceRequest request
    ) {
        log.info("API: Issue adjustment/replacement e-invoice for invoiceId={} actionType={}",
                invoiceId, request != null ? request.actionType() : null);
        EInvoiceErrorNoticeResponse notice = requireComplianceService().adjustOrReplaceInvoice(invoiceId, request);
        return ResponseEntity.ok(ApiResponse.ok(notice, "Đã lập hóa đơn điều chỉnh/thay thế theo Nghị định 70/2025/NĐ-CP."));
    }

    @GetMapping("/invoices/{invoiceId}/einvoice/history")
    @PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER')")
    public ResponseEntity<ApiResponse<EInvoiceComplianceHistoryResponse>> getEInvoiceHistory(
            @PathVariable UUID invoiceId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(requireComplianceService().getComplianceHistory(invoiceId)));
    }

    @GetMapping("/invoices/error-notices/by-modification-request/{requestId}")
    @PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER', 'SALES_STAFF')")
    public ResponseEntity<ApiResponse<List<EInvoiceErrorNoticeResponse>>> getNoticesByModificationRequest(
            @PathVariable UUID requestId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                requireComplianceService().getNoticesByModificationRequest(requestId)));
    }

    private ElectronicInvoiceComplianceService requireComplianceService() {
        if (electronicInvoiceComplianceService == null) {
            throw new IllegalStateException("ElectronicInvoiceComplianceService is not configured");
        }
        return electronicInvoiceComplianceService;
    }
}

