package com.aquasuite.ims.repository.catalog;

import com.aquasuite.ims.entity.catalog.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
public interface ProductImageRepository extends JpaRepository<ProductImage, UUID> {

    List<ProductImage> findByVariantId(UUID variantId);

    List<ProductImage> findByVariantIdIn(Collection<UUID> variantIds);

    List<ProductImage> findByProductId(UUID productId);

    List<ProductImage> findByProductIdIn(Collection<UUID> productIds);

    @Query("SELECT DISTINCT pi.variantId FROM ProductImage pi WHERE pi.variantId IS NOT NULL AND pi.imageUrl IS NOT NULL AND trim(pi.imageUrl) <> ''")
    Set<UUID> findDistinctVariantIdsWithImage();

    @Query("SELECT DISTINCT pi.productId FROM ProductImage pi WHERE pi.productId IS NOT NULL AND pi.imageUrl IS NOT NULL AND trim(pi.imageUrl) <> ''")
    Set<UUID> findDistinctProductIdsWithImage();

    @Modifying
    @Query("DELETE FROM ProductImage pi WHERE pi.variantId = :variantId")
    void deleteByVariantId(@Param("variantId") UUID variantId);

    @Modifying
    @Query("DELETE FROM ProductImage pi WHERE pi.productId = :productId")
    void deleteByProductId(@Param("productId") UUID productId);
}
