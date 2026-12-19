package com.aquasuite.ims.controller.finance;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.finance.request.ConfirmVoucherPaidRequest;
import com.aquasuite.ims.dto.finance.request.CreateCashAccountRequest;
import com.aquasuite.ims.dto.finance.request.CreatePaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.UpdateCashAccountRequest;
import com.aquasuite.ims.dto.finance.request.UpdatePaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.VoucherActionReasonRequest;
import com.aquasuite.ims.dto.finance.response.CashAccountLedgerResponse;
import com.aquasuite.ims.dto.finance.response.CashAccountResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherDetailResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherListItemResponse;
import com.aquasuite.ims.dto.finance.response.PaymentVoucherStatsResponse;
import com.aquasuite.ims.dto.finance.response.RefundCandidateResponse;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.service.finance.PaymentVoucherService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
 * Controller UC-26: Sổ quỹ tiền mặt/ngân hàng (S07-DN / S08-DN), Đề nghị thanh toán (05-TT),
 * Phiếu chi (02-TT), Ủy nhiệm chi (UNC) và Chi hoàn tiền khách hàng.
 */
@RestController
@RequestMapping("/api/v1/finance")
@RequiredArgsConstructor
public class PaymentVoucherController {

    private final PaymentVoucherService paymentVoucherService;

    // ── Cash & Bank Accounts ───────────────────────────────────────────────────

    @GetMapping("/cash-accounts")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<List<CashAccountResponse>> listCashAccounts() {
        return ApiResponse.ok(paymentVoucherService.listCashAccounts());
    }

    @PostMapping("/cash-accounts")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ApiResponse<CashAccountResponse> createCashAccount(
            @Valid @RequestBody CreateCashAccountRequest request) {
        return ApiResponse.ok(
                paymentVoucherService.createCashAccount(request),
                "Tạo tài khoản quỹ / ngân hàng thành công");
    }

    @PatchMapping("/cash-accounts/{id}")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ApiResponse<CashAccountResponse> updateCashAccount(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCashAccountRequest request) {
        return ApiResponse.ok(
                paymentVoucherService.updateCashAccount(id, request),
                "Cập nhật tài khoản quỹ / ngân hàng thành công");
    }

    @GetMapping("/cash-accounts/{id}/ledger")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<CashAccountLedgerResponse> getCashAccountLedger(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(paymentVoucherService.getCashAccountLedger(id, from, to));
    }

    // ── Payment Vouchers & Refund Disbursements ────────────────────────────────

    @GetMapping("/payment-vouchers")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PageResponse<PaymentVoucherListItemResponse>> listVouchers(
            @RequestParam(required = false) PaymentVoucherStatus status,
            @RequestParam(required = false) PaymentVoucherCategory voucherCategory,
            @RequestParam(required = false) UUID cashAccountId,
            @RequestParam(required = false) Boolean isPnlCounted,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "voucherDate") String sortBy,
            @RequestParam(defaultValue = "DESC") String direction) {
        return ApiResponse.ok(paymentVoucherService.listVouchers(
                status, voucherCategory, cashAccountId, isPnlCounted, keyword, from, to,
                page, size, sortBy, direction));
    }

    @GetMapping("/payment-vouchers/stats")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherStatsResponse> getVoucherStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(paymentVoucherService.getVoucherStats(from, to));
    }

    @GetMapping("/payment-vouchers/refund-candidates")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<List<RefundCandidateResponse>> listRefundCandidates() {
        return ApiResponse.ok(paymentVoucherService.listRefundCandidates());
    }

    @GetMapping("/payment-vouchers/by-refund/{refundTransactionId}")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER','SALES_STAFF')")
    public ApiResponse<PaymentVoucherListItemResponse> findByRefundTransactionId(
            @PathVariable UUID refundTransactionId) {
        return ApiResponse.ok(paymentVoucherService.findByRefundTransactionId(refundTransactionId).orElse(null));
    }

    @GetMapping("/payment-vouchers/by-goods-receipt/{receiptId}")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherListItemResponse> findByGoodsReceiptId(@PathVariable UUID receiptId) {
        return ApiResponse.ok(paymentVoucherService.findByGoodsReceiptId(receiptId).orElse(null));
    }

    @GetMapping("/payment-vouchers/{id}")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> getVoucherDetail(@PathVariable UUID id) {
        return ApiResponse.ok(paymentVoucherService.getVoucherDetail(id));
    }

    @PostMapping("/payment-vouchers")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> createVoucher(
            @Valid @RequestBody CreatePaymentVoucherRequest request) {
        return ApiResponse.ok(
                paymentVoucherService.createVoucher(request),
                "Tạo phiếu chi thành công");
    }

    @PostMapping("/payment-vouchers/goods-receipt/confirm-paid")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> createPaidGoodsReceiptVoucher(
            @Valid @RequestBody CreatePaymentVoucherRequest request) {
        return ApiResponse.ok(paymentVoucherService.createPaidGoodsReceiptVoucher(request),
                "Đã tạo phiếu chi và xác nhận thực chi");
    }

    @PutMapping("/payment-vouchers/{id}")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> updateDraftVoucher(
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePaymentVoucherRequest request) {
        return ApiResponse.ok(
                paymentVoucherService.updateDraftVoucher(id, request),
                "Cập nhật phiếu chi nháp thành công");
    }

    @PostMapping("/payment-vouchers/{id}/submit")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> submitVoucher(@PathVariable UUID id) {
        return ApiResponse.ok(
                paymentVoucherService.submitVoucher(id),
                "Đã trình duyệt phiếu chi");
    }

    @PostMapping("/payment-vouchers/{id}/cancel")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> cancelDraftVoucher(@PathVariable UUID id) {
        return ApiResponse.ok(
                paymentVoucherService.cancelDraftVoucher(id),
                "Đã hủy phiếu chi nháp");
    }

    @PostMapping("/payment-vouchers/{id}/approve")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> approveVoucher(@PathVariable UUID id) {
        return ApiResponse.ok(
                paymentVoucherService.approveVoucher(id),
                "Phê duyệt phiếu chi thành công");
    }

    @PostMapping("/payment-vouchers/{id}/reject")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> rejectVoucher(
            @PathVariable UUID id,
            @Valid @RequestBody VoucherActionReasonRequest request) {
        return ApiResponse.ok(
                paymentVoucherService.rejectVoucher(id, request),
                "Đã từ chối duyệt phiếu chi");
    }

    @PostMapping("/payment-vouchers/{id}/confirm-paid")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> confirmPaid(
            @PathVariable UUID id,
            @RequestBody(required = false) @Valid ConfirmVoucherPaidRequest request) {
        return ApiResponse.ok(
                paymentVoucherService.confirmPaid(id, request),
                "Đã xác nhận thực chi và ghi sổ quỹ thành công");
    }

    @PostMapping("/payment-vouchers/{id}/void")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ApiResponse<PaymentVoucherDetailResponse> voidVoucher(
            @PathVariable UUID id,
            @Valid @RequestBody VoucherActionReasonRequest request) {
        return ApiResponse.ok(
                paymentVoucherService.voidVoucher(id, request),
                "Đã hủy/đảo bút toán phiếu chi thành công");
    }
}
