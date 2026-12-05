package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupplierInvoiceRepository
        extends JpaRepository<SupplierInvoice, UUID>, JpaSpecificationExecutor<SupplierInvoice> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SupplierInvoice s WHERE s.supplierInvoiceId = :id")
    Optional<SupplierInvoice> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT COUNT(s) > 0 FROM SupplierInvoice s
            WHERE s.supplierId = :supplierId
              AND LOWER(s.supplierInvoiceNo) = LOWER(:invoiceNo)
              AND LOWER(COALESCE(s.invoiceSymbol, '')) = LOWER(COALESCE(:symbol, ''))
              AND s.status <> com.aquasuite.ims.enums.finance.SupplierInvoiceStatus.VOIDED
            """)
    boolean existsActiveDuplicate(
            @Param("supplierId") UUID supplierId,
            @Param("invoiceNo") String invoiceNo,
            @Param("symbol") String symbol);

    List<SupplierInvoice> findBySupplierIdAndStatusOrderByInvoiceDateAsc(
            UUID supplierId, SupplierInvoiceStatus status);

    List<SupplierInvoice> findBySupplierIdAndStatusOrderByDueDateAscInvoiceDateAsc(
            UUID supplierId, SupplierInvoiceStatus status);

    List<SupplierInvoice> findByPurchaseOrderIdAndStatus(
            UUID purchaseOrderId, SupplierInvoiceStatus status);

    List<SupplierInvoice> findByStatus(SupplierInvoiceStatus status);

    List<SupplierInvoice> findByStatusAndPaymentStatusNotOrderByDueDateAscInvoiceDateAsc(
            SupplierInvoiceStatus status, SupplierInvoicePaymentStatus excludedPaymentStatus);

    @Query("""
            SELECT s FROM SupplierInvoice s
            WHERE s.supplierId = :supplierId
              AND s.status = com.aquasuite.ims.enums.finance.SupplierInvoiceStatus.CONFIRMED
              AND s.paymentStatus <> com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus.PAID
            ORDER BY s.dueDate ASC, s.invoiceDate ASC, s.createdAt ASC
            """)
    List<SupplierInvoice> findUnpaidBySupplierForFifo(@Param("supplierId") UUID supplierId);

    long countByStatusAndMatchingStatusIn(
            SupplierInvoiceStatus status, Collection<ThreeWayMatchStatus> matchingStatuses);
}
