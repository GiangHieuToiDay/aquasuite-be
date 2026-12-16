package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.SupplierInvoiceItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface SupplierInvoiceItemRepository extends JpaRepository<SupplierInvoiceItem, UUID> {

    List<SupplierInvoiceItem> findBySupplierInvoiceId(UUID supplierInvoiceId);

    List<SupplierInvoiceItem> findBySupplierInvoiceIdIn(Collection<UUID> supplierInvoiceIds);

    void deleteBySupplierInvoiceId(UUID supplierInvoiceId);
}
