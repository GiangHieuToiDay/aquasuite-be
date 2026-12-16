package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.SupplierFinanceProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface SupplierFinanceProfileRepository extends JpaRepository<SupplierFinanceProfile, UUID> {

    List<SupplierFinanceProfile> findBySupplierIdIn(Collection<UUID> supplierIds);
}
