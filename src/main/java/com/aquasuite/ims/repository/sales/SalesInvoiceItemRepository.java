package com.aquasuite.ims.repository.sales;

import com.aquasuite.ims.entity.sales.SalesInvoiceItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Lưu các dòng hàng được sao lại tại thời điểm tạo/chỉnh sửa hóa đơn bán hàng. */
public interface SalesInvoiceItemRepository extends JpaRepository<SalesInvoiceItem, UUID> {
    @Query("""
            select i.orderItemId as orderItemId, i.variantId as variantId,
                   i.quantity as quantity, i.description as description
            from SalesInvoiceItem i where i.invoiceId = :id order by i.invoiceItemId
            """)
    List<DeliveryLine> findDeliveryLines(@Param("id") UUID id);

    @Query(value = """
            select order_item_id as "orderItemId", variant_id as "variantId", quantity, description
            from public.sales_invoice_items where invoice_id = :id order by invoice_item_id for update
            """, nativeQuery = true)
    List<DeliveryLine> lockDeliveryLines(@Param("id") UUID id);

    interface DeliveryLine {
        UUID getOrderItemId();
        UUID getVariantId();
        BigDecimal getQuantity();
        String getDescription();
    }

    List<SalesInvoiceItem> findByInvoiceIdOrderByInvoiceItemIdAsc(UUID invoiceId);

    List<SalesInvoiceItem> findByInvoiceIdIn(Collection<UUID> invoiceIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sii FROM SalesInvoiceItem sii WHERE sii.invoiceId IN :invoiceIds ORDER BY sii.invoiceId, sii.invoiceItemId")
    List<SalesInvoiceItem> findByInvoiceIdInForUpdate(@Param("invoiceIds") Collection<UUID> invoiceIds);

    void deleteByInvoiceId(UUID invoiceId);

    boolean existsByOrderItemIdAndInvoiceIdIn(UUID orderItemId, Collection<UUID> invoiceIds);
}
