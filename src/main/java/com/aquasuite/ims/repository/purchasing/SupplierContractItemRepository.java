package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SupplierContractItemRepository extends JpaRepository<SupplierContractItem, UUID> {

    List<SupplierContractItem> findBySupplierContract_SupplierContractIdOrderBySortOrderAsc(UUID supplierContractId);
}
