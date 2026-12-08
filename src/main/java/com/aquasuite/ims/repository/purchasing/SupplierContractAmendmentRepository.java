package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierContractAmendment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SupplierContractAmendmentRepository extends JpaRepository<SupplierContractAmendment, UUID> {

    List<SupplierContractAmendment> findBySupplierContractIdOrderByCreatedAtDesc(UUID supplierContractId);

    boolean existsBySupplierContractId(UUID supplierContractId);
}
