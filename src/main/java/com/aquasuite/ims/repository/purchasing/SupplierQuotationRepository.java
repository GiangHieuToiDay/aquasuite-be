package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupplierQuotationRepository
        extends JpaRepository<SupplierQuotation, UUID>, JpaSpecificationExecutor<SupplierQuotation> {

    @Query("SELECT MAX(s.quotationCode) FROM SupplierQuotation s WHERE s.quotationCode LIKE :prefix")
    Optional<String> findMaxQuotationCodeWithPrefix(@Param("prefix") String prefix);

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN TRUE ELSE FALSE END
            FROM SupplierQuotation s
            WHERE s.supplierId = :supplierId
              AND s.status <> com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus.ARCHIVED
              AND s.supplierQuoteNo IS NOT NULL
              AND LOWER(TRIM(s.supplierQuoteNo)) = LOWER(TRIM(:quoteNo))
              AND (:excludeId IS NULL OR s.supplierQuotationId <> :excludeId)
            """)
    boolean existsActiveSupplierQuoteNo(
            @Param("supplierId") UUID supplierId,
            @Param("quoteNo") String quoteNo,
            @Param("excludeId") UUID excludeId);
}
