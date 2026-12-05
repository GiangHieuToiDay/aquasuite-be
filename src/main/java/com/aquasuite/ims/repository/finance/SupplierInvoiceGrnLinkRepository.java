package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.SupplierInvoiceGrnLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface SupplierInvoiceGrnLinkRepository extends JpaRepository<SupplierInvoiceGrnLink, UUID> {

    List<SupplierInvoiceGrnLink> findBySupplierInvoiceId(UUID supplierInvoiceId);

    List<SupplierInvoiceGrnLink> findBySupplierInvoiceIdIn(Collection<UUID> supplierInvoiceIds);

    List<SupplierInvoiceGrnLink> findByGoodsReceiptIdIn(Collection<UUID> goodsReceiptIds);

    void deleteBySupplierInvoiceId(UUID supplierInvoiceId);
}
