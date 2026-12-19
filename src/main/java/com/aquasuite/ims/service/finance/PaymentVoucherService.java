package com.aquasuite.ims.service.finance;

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

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentVoucherService {

    List<CashAccountResponse> listCashAccounts();

    CashAccountResponse createCashAccount(CreateCashAccountRequest request);

    CashAccountResponse updateCashAccount(UUID cashAccountId, UpdateCashAccountRequest request);

    CashAccountLedgerResponse getCashAccountLedger(UUID cashAccountId, LocalDate from, LocalDate to);

    PageResponse<PaymentVoucherListItemResponse> listVouchers(
            PaymentVoucherStatus status,
            PaymentVoucherCategory voucherCategory,
            UUID cashAccountId,
            Boolean isPnlCounted,
            String keyword,
            LocalDate from,
            LocalDate to,
            int page,
            int size,
            String sortBy,
            String direction);

    PaymentVoucherStatsResponse getVoucherStats(LocalDate from, LocalDate to);

    List<RefundCandidateResponse> listRefundCandidates();

    Optional<PaymentVoucherListItemResponse> findByRefundTransactionId(UUID refundTransactionId);

    PaymentVoucherDetailResponse getVoucherDetail(UUID voucherId);

    Optional<PaymentVoucherListItemResponse> findByGoodsReceiptId(UUID receiptId);

    PaymentVoucherDetailResponse createVoucher(CreatePaymentVoucherRequest request);

    PaymentVoucherDetailResponse createPaidGoodsReceiptVoucher(CreatePaymentVoucherRequest request);

    PaymentVoucherDetailResponse updateDraftVoucher(UUID voucherId, UpdatePaymentVoucherRequest request);

    PaymentVoucherDetailResponse submitVoucher(UUID voucherId);

    PaymentVoucherDetailResponse cancelDraftVoucher(UUID voucherId);

    PaymentVoucherDetailResponse approveVoucher(UUID voucherId);

    PaymentVoucherDetailResponse rejectVoucher(UUID voucherId, VoucherActionReasonRequest request);

    PaymentVoucherDetailResponse confirmPaid(UUID voucherId, ConfirmVoucherPaidRequest request);

    PaymentVoucherDetailResponse voidVoucher(UUID voucherId, VoucherActionReasonRequest request);
}
