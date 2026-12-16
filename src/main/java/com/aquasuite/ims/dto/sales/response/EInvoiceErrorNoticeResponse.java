package com.aquasuite.ims.dto.sales.response;

import com.aquasuite.ims.enums.sales.EInvoiceActionType;
import com.aquasuite.ims.enums.sales.EInvoiceErrorCategory;
import com.aquasuite.ims.enums.sales.TaxAuthorityNoticeStatus;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * DTO chi tiết Thông báo sai sót Mẫu 04/SS-HĐĐT hoặc Biên bản thỏa thuận Điều chỉnh / Thay thế HĐĐT.
 */
public record EInvoiceErrorNoticeResponse(
        UUID noticeId,
        String noticeCode,
        UUID originalInvoiceId,
        String originalInvoiceCode,
        UUID resultingInvoiceId,
        String resultingInvoiceCode,
        UUID modificationRequestId,
        EInvoiceActionType actionType,
        EInvoiceErrorCategory errorCategory,
        String agreementDocNo,
        LocalDate agreementDate,
        String agreementFileUrl,
        String legalReferenceText,
        String errorReason,
        TaxAuthorityNoticeStatus taxAuthorityStatus,
        String providerReferenceId,
        UUID createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
