package com.aquasuite.ims.repository.dashboard.projection;

/** Projection số lượng các công việc đang chờ xử lý trên toàn cửa hàng. */
public interface PendingWorkProjection {
    long getOrdersPendingConfirmation();

    long getPaymentsPendingVerification();

    long getQuotationsPendingApproval();

    long getOrderModificationRequestsPending();

    long getCreditProfileRequestsPending();

    long getWarrantyTicketsOpen();

    long getDeliveriesWithIssues();

    long getPurchaseOrdersAwaitingReceipt();

    long getReceiptsUnallocated();
}
