package com.aquasuite.ims.repository.sales;

import com.aquasuite.ims.entity.sales.SalesInvoice;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn hóa đơn bán hàng theo khách, đơn, đợt giao và khóa cập nhật. */
public interface SalesInvoiceRepository extends JpaRepository<SalesInvoice, UUID>, JpaSpecificationExecutor<SalesInvoice> {
    /**
     * Lấy hóa đơn của các khách được yêu cầu.
     * @param customerIds các mã khách hàng
     * @return danh sách hóa đơn phù hợp
     */
    List<SalesInvoice> findByCustomerIdIn(Collection<UUID> customerIds);

    List<SalesInvoice> findByInvoiceIdIn(Collection<UUID> invoiceIds);
    /**
     * Tìm hóa đơn theo đơn và loại, ví dụ hóa đơn cửa hàng loại STORE.
     * @param orderId mã đơn hàng
     * @param invoiceType loại hóa đơn cần tìm
     * @return hóa đơn phù hợp nếu có
     */
    Optional<SalesInvoice> findByOrderIdAndInvoiceType(UUID orderId, String invoiceType);

    /** Read model for Finance UC-24/UC-63 after external electronic-invoice integration succeeds. */
    @Query("select invoice from SalesInvoice invoice where invoice.orderId = :orderId "
            + "and upper(invoice.status) in ('ISSUED', 'DISPATCHED') "
            + "and invoice.providerInvoiceId is not null and trim(invoice.providerInvoiceId) <> '' "
            + "and invoice.signedAt is not null "
            + "order by invoice.signedAt asc, invoice.invoiceId asc")
    List<SalesInvoice> findElectronicallyIntegratedInvoicesByOrderId(@Param("orderId") UUID orderId);

    List<SalesInvoice> findByOrderIdOrderByBatchNoAscCreatedAtAsc(UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM SalesInvoice si WHERE si.orderId = :orderId ORDER BY si.batchNo, si.createdAt")
    List<SalesInvoice> findByOrderIdForUpdate(@Param("orderId") UUID orderId);

    List<SalesInvoice> findByOrderIdAndStatusOrderByBatchNoAscCreatedAtAsc(UUID orderId, String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM SalesInvoice si WHERE si.invoiceId = :invoiceId")
    Optional<SalesInvoice> findByInvoiceIdForUpdate(@Param("invoiceId") UUID invoiceId);

    boolean existsByOrderIdAndStatus(UUID orderId, String status);

    long countByOrderIdAndStatusNot(UUID orderId, String status);

//    List<SalesInvoice> findByOrderIdOrderByIssueDateDesc(UUID orderId);

    List<SalesInvoice> findByOrderIdOrderByIssueDateDesc(UUID orderId);

    @Query("SELECT COUNT(si) FROM SalesInvoice si WHERE upper(si.status) = 'DRAFT'")
    long countDraftInvoices();

    @Query("SELECT COUNT(si) FROM SalesInvoice si "
            + "WHERE upper(si.status) in ('ISSUED', 'DISPATCHED') "
            + "AND (si.providerInvoiceId IS NULL OR trim(si.providerInvoiceId) = '' OR si.signedAt IS NULL)")
    long countPendingElectronicLink();

    @Query("SELECT COUNT(si) FROM SalesInvoice si "
            + "WHERE si.providerInvoiceId IS NOT NULL AND trim(si.providerInvoiceId) <> '' "
            + "AND si.signedAt IS NOT NULL")
    long countElectronicallyLinked();
}
