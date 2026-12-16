package com.aquasuite.ims.dto.sales.response;

/** Thống kê tổng quan hóa đơn bán hàng và trạng thái liên kết hóa đơn điện tử. */
public record SalesInvoiceStatsResponse(
        long totalInvoices,
        long pendingElectronicLink,
        long electronicallyLinked,
        long draftInvoices
) {}
