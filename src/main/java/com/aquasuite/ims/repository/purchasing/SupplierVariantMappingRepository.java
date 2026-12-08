package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierVariantMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupplierVariantMappingRepository extends JpaRepository<SupplierVariantMapping, UUID> {

    @Query("""
            SELECT m FROM SupplierVariantMapping m
            WHERE m.supplierId = :supplierId
              AND LOWER(TRIM(m.supplierItemCode)) = LOWER(TRIM(:supplierItemCode))
            """)
    Optional<SupplierVariantMapping> findBySupplierIdAndItemCodeNormalized(
            @Param("supplierId") UUID supplierId,
            @Param("supplierItemCode") String supplierItemCode);

    List<SupplierVariantMapping> findBySupplierIdOrderByUpdatedAtDesc(UUID supplierId);
}
