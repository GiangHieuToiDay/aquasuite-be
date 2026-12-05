package com.aquasuite.ims.service.sales;

import com.aquasuite.ims.dto.sales.request.AdjustOrReplaceEInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.CreateNotice04SsRequest;
import com.aquasuite.ims.dto.sales.request.IssueElectronicInvoiceRequest;
import com.aquasuite.ims.dto.sales.request.SendElectronicInvoiceEmailRequest;
import com.aquasuite.ims.dto.sales.response.EInvoiceComplianceHistoryResponse;
import com.aquasuite.ims.dto.sales.response.EInvoiceErrorNoticeResponse;
import com.aquasuite.ims.dto.sales.response.EInvoiceIntegrationLogResponse;
import com.aquasuite.ims.dto.sales.response.SalesInvoiceResponse;

import java.util.List;
import java.util.UUID;

/**
 * Dịch vụ nghiệp vụ UC-28: Phát hành Hóa đơn điện tử qua Provider Adapter, gửi email HĐĐT,
 * lập Thông báo sai sót Mẫu 04/SS-HĐĐT và lập Hóa đơn Điều chỉnh / Thay thế theo Nghị định 70/2025/NĐ-CP
 * và Thông tư 32/2025/TT-BTC.
 */
public interface ElectronicInvoiceComplianceService {

    SalesInvoiceResponse issueElectronicInvoice(UUID invoiceId, IssueElectronicInvoiceRequest request);

    EInvoiceIntegrationLogResponse sendElectronicInvoiceEmail(UUID invoiceId, SendElectronicInvoiceEmailRequest request);

    EInvoiceErrorNoticeResponse submitNotice04Ss(UUID invoiceId, CreateNotice04SsRequest request);

    EInvoiceErrorNoticeResponse adjustOrReplaceInvoice(UUID invoiceId, AdjustOrReplaceEInvoiceRequest request);

    EInvoiceComplianceHistoryResponse getComplianceHistory(UUID invoiceId);

    List<EInvoiceErrorNoticeResponse> getNoticesByModificationRequest(UUID modificationRequestId);
}
