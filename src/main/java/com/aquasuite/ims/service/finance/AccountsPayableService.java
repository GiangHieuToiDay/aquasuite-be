package com.aquasuite.ims.service.finance;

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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface AccountsPayableService {

    PageResponse<SupplierPayableSummaryResponse> listSuppliers(
            String keyword,
            boolean hasDebtOnly,
            int page,
            int size,
            String sortBy,
            String direction);

    SupplierFinanceProfileResponse updateSupplierFinanceProfile(
            UUID supplierId,
            UpdateSupplierFinanceProfileRequest request,
            UUID actorId);

    StatementDocument exportReconciliationMinutesPdf(UUID supplierId, LocalDate from, LocalDate to);

    PageResponse<SupplierInvoiceListItemResponse> listSupplierInvoices(
            UUID supplierId,
            ThreeWayMatchStatus matchingStatus,
            SupplierInvoicePaymentStatus paymentStatus,
            boolean overdueOnly,
            String keyword,
            int page,
            int size,
            String sortBy,
            String direction);

    List<PoMatchingCandidateResponse> getPoCandidates(UUID supplierId);

    SupplierInvoiceDetailResponse createSupplierInvoice(
            CreateSupplierInvoiceRequest request,
            UUID actorId);

    SupplierInvoiceDetailResponse getSupplierInvoiceDetail(UUID supplierInvoiceId);

    SupplierInvoiceDetailResponse reEvaluateMatching(UUID supplierInvoiceId, UUID actorId);

    SupplierInvoiceDetailResponse approveDiscrepancy(
            UUID supplierInvoiceId,
            ApproveSupplierDiscrepancyRequest request,
            UUID actorId);

    ProposedPaymentVoucherResponse proposePaymentVoucher(
            ProposeSupplierPaymentVoucherRequest request,
            UUID actorId);
}
