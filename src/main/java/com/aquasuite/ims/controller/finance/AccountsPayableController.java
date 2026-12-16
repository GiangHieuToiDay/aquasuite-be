package com.aquasuite.ims.controller.finance;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.finance.request.ApproveSupplierDiscrepancyRequest;
import com.aquasuite.ims.dto.finance.request.CreateSupplierInvoiceRequest;
import com.aquasuite.ims.dto.finance.request.ProposeSupplierPaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.UpdateSupplierFinanceProfileRequest;
import com.aquasuite.ims.dto.finance.response.PoMatchingCandidateResponse;
import com.aquasuite.ims.dto.finance.response.ProposedPaymentVoucherResponse;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.dto.finance.response.SupplierFinanceProfileResponse;
import com.aquasuite.ims.dto.finance.response.SupplierInvoiceDetailResponse;
import com.aquasuite.ims.dto.finance.response.SupplierInvoiceListItemResponse;
import com.aquasuite.ims.dto.finance.response.SupplierPayableSummaryResponse;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.aquasuite.ims.service.finance.AccountsPayableService;
import com.aquasuite.ims.service.iam.IamQueryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Controller UC-27: Công nợ Phải trả Nhà cung cấp, Đối chiếu 3 chiều (PO ↔ GRN ↔ Invoice)
 * và Biên bản đối chiếu công nợ AP.
 */
@RestController
@RequestMapping("/api/v1/finance/payables")
@RequiredArgsConstructor
public class AccountsPayableController {

    private final AccountsPayableService accountsPayableService;
    private final IamQueryService iamApi;

    @GetMapping("/suppliers")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PageResponse<SupplierPayableSummaryResponse>> listSuppliers(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean hasDebtOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "supplierName") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {
        return ApiResponse.ok(accountsPayableService.listSuppliers(
                keyword, hasDebtOnly, page, size, sortBy, direction));
    }

    @PutMapping("/suppliers/{supplierId}/finance-profile")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<SupplierFinanceProfileResponse> updateSupplierFinanceProfile(
            @PathVariable UUID supplierId,
            @Valid @RequestBody UpdateSupplierFinanceProfileRequest request) {
        return ApiResponse.ok(
                accountsPayableService.updateSupplierFinanceProfile(supplierId, request, iamApi.getCurrentUserId()),
                "Cập nhật thông tin tài chính nhà cung cấp thành công");
    }

    @GetMapping("/suppliers/{supplierId}/reconciliation-minutes.pdf")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ResponseEntity<byte[]> exportReconciliationMinutesPdf(
            @PathVariable UUID supplierId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        StatementDocument document = accountsPayableService.exportReconciliationMinutesPdf(supplierId, from, to);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + document.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_PDF)
                .body(document.bytes());
    }

    @GetMapping("/supplier-invoices")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PageResponse<SupplierInvoiceListItemResponse>> listSupplierInvoices(
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) ThreeWayMatchStatus matchingStatus,
            @RequestParam(required = false) SupplierInvoicePaymentStatus paymentStatus,
            @RequestParam(defaultValue = "false") boolean overdueOnly,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "invoiceDate") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {
        return ApiResponse.ok(accountsPayableService.listSupplierInvoices(
                supplierId, matchingStatus, paymentStatus, overdueOnly, keyword, page, size, sortBy, direction));
    }

    @GetMapping("/supplier-invoices/po-candidates")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<List<PoMatchingCandidateResponse>> getPoCandidates(
            @RequestParam(required = false) UUID supplierId) {
        return ApiResponse.ok(accountsPayableService.getPoCandidates(supplierId));
    }

    @PostMapping("/supplier-invoices")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<SupplierInvoiceDetailResponse> createSupplierInvoice(
            @Valid @RequestBody CreateSupplierInvoiceRequest request) {
        return ApiResponse.ok(
                accountsPayableService.createSupplierInvoice(request, iamApi.getCurrentUserId()),
                "Ghi nhận hóa đơn nhà cung cấp và đối chiếu 3 chiều thành công");
    }

    @GetMapping("/supplier-invoices/{id}")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<SupplierInvoiceDetailResponse> getSupplierInvoiceDetail(@PathVariable UUID id) {
        return ApiResponse.ok(accountsPayableService.getSupplierInvoiceDetail(id));
    }

    @PostMapping("/supplier-invoices/{id}/re-evaluate-matching")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<SupplierInvoiceDetailResponse> reEvaluateMatching(@PathVariable UUID id) {
        return ApiResponse.ok(
                accountsPayableService.reEvaluateMatching(id, iamApi.getCurrentUserId()),
                "Đã chạy lại đối chiếu 3 chiều cho hóa đơn nhà cung cấp");
    }

    @PostMapping("/supplier-invoices/{id}/approve-discrepancy")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ApiResponse<SupplierInvoiceDetailResponse> approveDiscrepancy(
            @PathVariable UUID id,
            @Valid @RequestBody ApproveSupplierDiscrepancyRequest request) {
        return ApiResponse.ok(
                accountsPayableService.approveDiscrepancy(id, request, iamApi.getCurrentUserId()),
                "Đã phê duyệt ngoại lệ chênh lệch đối chiếu 3 chiều");
    }

    @PostMapping("/supplier-invoices/propose-payment-voucher")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<ProposedPaymentVoucherResponse> proposePaymentVoucher(
            @Valid @RequestBody ProposeSupplierPaymentVoucherRequest request) {
        return ApiResponse.ok(
                accountsPayableService.proposePaymentVoucher(request, iamApi.getCurrentUserId()),
                "Đã tạo đề nghị thanh toán công nợ nhà cung cấp");
    }
}
