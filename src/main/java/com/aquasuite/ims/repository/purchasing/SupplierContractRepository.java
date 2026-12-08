package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupplierContractRepository
        extends JpaRepository<SupplierContract, UUID>, JpaSpecificationExecutor<SupplierContract> {

    @Query("SELECT MAX(c.contractCode) FROM SupplierContract c WHERE c.contractCode LIKE :prefix")
    Optional<String> findMaxContractCodeWithPrefix(@Param("prefix") String prefix);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM SupplierContract c WHERE c.supplierContractId = :id")
    Optional<SupplierContract> findByIdForUpdate(@Param("id") UUID id);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))) AS locked", nativeQuery = true)
    int lockAdvisoryGate(@Param("key") String key);

    @Query("""
            SELECT CASE WHEN COUNT(c) > 0 THEN TRUE ELSE FALSE END
            FROM SupplierContract c
            WHERE c.supplierId = :supplierId
              AND c.status <> com.aquasuite.ims.enums.purchasing.SupplierContractStatus.ARCHIVED
              AND c.contractNo IS NOT NULL
              AND LOWER(TRIM(c.contractNo)) = LOWER(TRIM(:contractNo))
              AND (:excludeId IS NULL OR c.supplierContractId <> :excludeId)
            """)
    boolean existsActiveContractNo(
            @Param("supplierId") UUID supplierId,
            @Param("contractNo") String contractNo,
            @Param("excludeId") UUID excludeId);

    @Query("""
            SELECT DISTINCT c FROM SupplierContract c
            LEFT JOIN FETCH c.items
            WHERE c.supplierId = :supplierId
              AND c.status = com.aquasuite.ims.enums.purchasing.SupplierContractStatus.ACTIVE
              AND c.effectiveFrom <= :effectiveTo
              AND c.effectiveTo >= :effectiveFrom
              AND c.supplierContractId <> :currentId
              AND (:replacedId IS NULL OR c.supplierContractId <> :replacedId)
            """)
    List<SupplierContract> findOverlappingActiveContracts(
            @Param("supplierId") UUID supplierId,
            @Param("effectiveFrom") LocalDate effectiveFrom,
            @Param("effectiveTo") LocalDate effectiveTo,
            @Param("currentId") UUID currentId,
            @Param("replacedId") UUID replacedId);

    @Query("""
            SELECT DISTINCT c FROM SupplierContract c
            LEFT JOIN FETCH c.items
            WHERE c.status = com.aquasuite.ims.enums.purchasing.SupplierContractStatus.ACTIVE
              AND c.effectiveFrom <= :today
              AND c.effectiveTo >= :today
              AND (:supplierId IS NULL OR c.supplierId = :supplierId)
            """)
    List<SupplierContract> findEffectiveContractsOnDate(
            @Param("supplierId") UUID supplierId,
            @Param("today") LocalDate today);

    Optional<SupplierContract> findFirstBySourceQuotationIdAndStatusNotOrderByCreatedAtDesc(
            UUID sourceQuotationId, SupplierContractStatus excludedStatus);

    boolean existsByPreviousContractId(UUID previousContractId);
}
