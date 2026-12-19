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
    String DELIVERY_HEADER = """
            select i.invoiceId as invoiceId, i.invoiceCode as invoiceCode, i.orderId as orderId,
                   i.invoiceType as invoiceType, i.status as status from SalesInvoice i
            """;

    @Query(DELIVERY_HEADER + """
            where i.orderId = :orderId
              and i.status = 'ISSUED'
              and upper(coalesce(i.invoiceType, '')) <> 'ADJUSTMENT'
              and not exists (
                  select 1 from SalesInvoice r
                  where r.originalInvoiceId = i.invoiceId
                    and upper(coalesce(r.invoiceType, '')) = 'REPLACEMENT'
                    and upper(coalesce(r.status, '')) <> 'CANCELLED'
              )
            order by i.invoiceCode, i.invoiceId
            """)
    List<DeliveryHeader> findIssuedDeliveryHeaders(@Param("orderId") UUID orderId);

    @Query(DELIVERY_HEADER + "where i.invoiceId = :id")
    Optional<DeliveryHeader> findDeliveryHeader(@Param("id") UUID id);

    @Query(value = """
            select invoice_id as "invoiceId", invoice_code as "invoiceCode", order_id as "orderId",
                   invoice_type as "invoiceType", status
            from public.sales_invoices where invoice_id = :id for update
            """, nativeQuery = true)
    Optional<DeliveryHeader> lockDeliveryHeader(@Param("id") UUID id);

    interface DeliveryHeader {
        UUID getInvoiceId();
        String getInvoiceCode();
        UUID getOrderId();
        String getInvoiceType();
        String getStatus();
    }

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

    @Query(value = """
            with recursive store_chain as (
              select invoice_id from public.sales_invoices
                where order_id = :orderId and invoice_type = 'STORE'
              union
              select child.invoice_id from public.sales_invoices child
                join store_chain parent on child.original_invoice_id = parent.invoice_id
                where child.order_id = :orderId and child.invoice_type = 'INTERNAL_REPLACEMENT'
            )
            select si.* from public.sales_invoices si join store_chain chain on chain.invoice_id = si.invoice_id
              where si.invoice_type = 'INTERNAL_REPLACEMENT' and upper(si.status) <> 'CANCELLED'
              order by si.created_at desc, si.invoice_id desc limit 1
            """, nativeQuery = true)
    Optional<SalesInvoice> findActiveInternalReplacementForStore(@Param("orderId") UUID orderId);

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

    @Query("select si.orderId from SalesInvoice si where si.invoiceId = :invoiceId")
    Optional<UUID> findOrderIdByInvoiceId(@Param("invoiceId") UUID invoiceId);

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
