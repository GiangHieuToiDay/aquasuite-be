package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SupplierQuotationItemRepository extends JpaRepository<SupplierQuotationItem, UUID> {
    List<SupplierQuotationItem> findBySupplierQuotationSupplierQuotationIdOrderBySortOrderAsc(UUID supplierQuotationId);
}
