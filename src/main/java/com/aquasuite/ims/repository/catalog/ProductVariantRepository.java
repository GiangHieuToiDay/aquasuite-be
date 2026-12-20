package com.aquasuite.ims.repository.catalog;

import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<ProductVariant> {

    Optional<ProductVariant> findBySku(String sku);

    Optional<ProductVariant> findBySkuIgnoreCase(String sku);

    List<ProductVariant> findByStatus(VariantStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT variant FROM ProductVariant variant WHERE variant.productId = :productId AND variant.variantId = :variantId")
    Optional<ProductVariant> findByProductIdAndVariantIdForUpdate(
            @Param("productId") UUID productId,
            @Param("variantId") UUID variantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT variant FROM ProductVariant variant WHERE variant.variantId = :variantId")
    Optional<ProductVariant> findByVariantIdForUpdate(@Param("variantId") UUID variantId);

    List<ProductVariant> findBySkuIn(Collection<String> skus);

    List<ProductVariant> findByProductId(UUID productId);

    List<ProductVariant> findByProductIdIn(Collection<UUID> productIds);

    List<ProductVariant> findByWarrantyPolicyId(UUID warrantyPolicyId);

    long countByWarrantyPolicyId(UUID warrantyPolicyId);

    boolean existsBySku(String sku);

    boolean existsBySkuIgnoreCase(String sku);

    boolean existsBySkuAndVariantIdNot(String sku, UUID variantId);

    @Modifying
    @Query("DELETE FROM ProductVariant pv WHERE pv.productId = :productId")
    void deleteByProductId(@Param("productId") UUID productId);

    Page<ProductVariant> findByProductIdAndStatusNot(UUID productId, VariantStatus status, Pageable pageable);

    @Query("SELECT v FROM ProductVariant v WHERE v.productId = :productId AND v.status <> 'DELETED' " +
            "AND (:status IS NULL OR v.status = :status) " +
            "AND (:missingPrice = false OR v.sellingPrice IS NULL) " +
            "AND (:keyword IS NULL " +
            "OR lower(v.sku) LIKE cast(:keyword as String) " +
            "OR lower(v.variantName) LIKE cast(:keyword as String) " +
            "OR lower(coalesce(v.color, '')) LIKE cast(:keyword as String) " +
            "OR lower(coalesce(v.size, '')) LIKE cast(:keyword as String))")
    Page<ProductVariant> search(
            @Param("productId") UUID productId,
            @Param("keyword") String keyword,
            @Param("status") VariantStatus status,
            @Param("missingPrice") boolean missingPrice,
            Pageable pageable);

    @Query(value = "SELECT v FROM ProductVariant v WHERE v.productId = :productId AND v.status <> 'DELETED' " +
            "AND (:status IS NULL OR v.status = :status) " +
            "AND (:missingPrice = false OR v.sellingPrice IS NULL) " +
            "AND (:keyword IS NULL " +
            "OR lower(v.sku) LIKE cast(:keyword as String) " +
            "OR lower(v.variantName) LIKE cast(:keyword as String) " +
            "OR lower(coalesce(v.color, '')) LIKE cast(:keyword as String) " +
            "OR lower(coalesce(v.size, '')) LIKE cast(:keyword as String)) " +
            "ORDER BY " +
            "CASE WHEN v.sellingPrice IS NULL THEN 1 ELSE 0 END ASC, " +
            "CASE WHEN :sortDir = 'ASC' THEN (v.sellingPrice - v.costPrice) END ASC, " +
            "CASE WHEN :sortDir = 'DESC' THEN (v.sellingPrice - v.costPrice) END DESC, " +
            "v.variantId ASC",
            countQuery = "SELECT COUNT(v) FROM ProductVariant v WHERE v.productId = :productId AND v.status <> 'DELETED' " +
                    "AND (:status IS NULL OR v.status = :status) " +
                    "AND (:missingPrice = false OR v.sellingPrice IS NULL) " +
                    "AND (:keyword IS NULL " +
                    "OR lower(v.sku) LIKE cast(:keyword as String) " +
                    "OR lower(v.variantName) LIKE cast(:keyword as String) " +
                    "OR lower(coalesce(v.color, '')) LIKE cast(:keyword as String) " +
                    "OR lower(coalesce(v.size, '')) LIKE cast(:keyword as String))")
    Page<ProductVariant> searchByProfit(
            @Param("productId") UUID productId,
            @Param("keyword") String keyword,
            @Param("status") VariantStatus status,
            @Param("missingPrice") boolean missingPrice,
            @Param("sortDir") String sortDir,
            Pageable pageable);

    long countByProductIdAndStatusNot(UUID productId, VariantStatus status);

    long countByProductIdAndStatus(UUID productId, VariantStatus status);

    long countByProductIdAndStatusNotAndSellingPriceIsNull(UUID productId, VariantStatus status);

    @Query("SELECT DISTINCT pv.color FROM ProductVariant pv WHERE pv.color IS NOT NULL AND pv.color <> '' AND cast(pv.status as string) = 'ACTIVE' ORDER BY pv.color ASC")
    List<String> findDistinctActiveColors();

    @Query("SELECT DISTINCT pv.size FROM ProductVariant pv WHERE pv.size IS NOT NULL AND pv.size <> '' AND cast(pv.status as string) = 'ACTIVE' ORDER BY pv.size ASC")
    List<String> findDistinctActiveSizes();

    @Query("SELECT MIN(pv.sellingPrice) FROM ProductVariant pv WHERE cast(pv.status as string) = 'ACTIVE'")
    BigDecimal findMinActiveSellingPrice();

    @Query("SELECT MAX(pv.sellingPrice) FROM ProductVariant pv WHERE cast(pv.status as string) = 'ACTIVE'")
    BigDecimal findMaxActiveSellingPrice();

    @Query("SELECT DISTINCT pv.productId FROM ProductVariant pv WHERE cast(pv.status as string) = 'ACTIVE' AND pv.sellingPrice >= :minPrice AND pv.sellingPrice <= :maxPrice")
    Set<UUID> findProductIdsByPriceRange(@Param("minPrice") BigDecimal minPrice, @Param("maxPrice") BigDecimal maxPrice);

    @Query("SELECT DISTINCT pv.productId FROM ProductVariant pv WHERE cast(pv.status as string) = 'ACTIVE' AND LOWER(pv.color) = LOWER(:color)")
    Set<UUID> findProductIdsByColor(@Param("color") String color);

    @Query("SELECT DISTINCT pv.productId FROM ProductVariant pv WHERE cast(pv.status as string) = 'ACTIVE' AND LOWER(pv.size) = LOWER(:size)")
    Set<UUID> findProductIdsBySize(@Param("size") String size);

    @Query("SELECT DISTINCT pv.productId FROM ProductVariant pv WHERE cast(pv.status as string) = 'ACTIVE' AND (LOWER(pv.sku) LIKE LOWER(CONCAT('%', :kw, '%')) OR LOWER(pv.variantName) LIKE LOWER(CONCAT('%', :kw, '%')))")
    Set<UUID> findProductIdsByVariantKeyword(@Param("kw") String keyword);
}
