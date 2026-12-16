package com.aquasuite.ims.repository.dashboard;

import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.repository.dashboard.projection.BrandValuationProjection;
import com.aquasuite.ims.repository.dashboard.projection.CategoryValuationProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryValuationItemProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryValuationSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.WarehouseValuationProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository chỉ đọc phục vụ báo cáo định giá tồn kho (FE-11).
 * Hỗ trợ 2 cơ sở đơn giá vốn: CATALOG_COST (product_variants.cost_price)
 * và WEIGHTED_RECEIPT_COST (bình quân từ goods_receipt_items của phiếu CONFIRMED, fallback về CATALOG_COST).
 */
public interface InventoryValuationReportRepository extends Repository<Inventory, UUID> {

    String BASE_CTE = """
            WITH receipt_costs AS (
                SELECT gri.variant_id,
                       ROUND(SUM(gri.line_total) / NULLIF(SUM(gri.quantity), 0), 2) AS avg_unit_cost
                FROM public.goods_receipt_items gri
                JOIN public.goods_receipts gr ON gr.goods_receipt_id = gri.goods_receipt_id
                WHERE UPPER(gr.status) = 'CONFIRMED'
                  AND gri.quantity > 0
                  AND gri.unit_cost > 0
                GROUP BY gri.variant_id
            ),
            last_outbound AS (
                SELECT sm.variant_id,
                       MAX(sm.created_at) AS last_outbound_at
                FROM public.stock_movements sm
                WHERE UPPER(sm.movement_type) = 'STOCK_DISPATCH'
                GROUP BY sm.variant_id
            ),
            first_movement AS (
                SELECT sm.variant_id,
                       MIN(sm.created_at) AS first_movement_at
                FROM public.stock_movements sm
                GROUP BY sm.variant_id
            ),
            base_rows AS (
                SELECT i.inventory_id,
                       i.variant_id,
                       p.product_id,
                       v.sku,
                       p.product_name,
                       v.variant_name,
                       v.color,
                       v.size,
                       v.unit,
                       c.category_id,
                       c.category_code,
                       c.category_name,
                       b.brand_id,
                       COALESCE(b.brand_code, 'UNBRANDED') AS brand_code,
                       COALESCE(b.brand_name, 'Không xác định') AS brand_name,
                       i.warehouse_code,
                       UPPER(v.status) AS variant_status,
                       CASE
                           WHEN (i.on_hand_qty - i.reserved_qty) <= 0 THEN 'OUT_OF_STOCK'
                           WHEN i.minimum_qty > 0 AND (i.on_hand_qty - i.reserved_qty) <= i.minimum_qty THEN 'LOW_STOCK'
                           ELSE 'IN_STOCK'
                       END AS stock_status,
                       i.on_hand_qty,
                       i.reserved_qty,
                       (i.on_hand_qty - i.reserved_qty) AS available_qty,
                       i.minimum_qty,
                       CASE
                           WHEN CAST(:costBasis AS VARCHAR) = 'WEIGHTED_RECEIPT_COST'
                                AND rc.avg_unit_cost IS NOT NULL
                                AND rc.avg_unit_cost > 0
                           THEN rc.avg_unit_cost
                           ELSE COALESCE(v.cost_price, 0)
                       END AS unit_cost,
                       v.selling_price,
                       lo.last_outbound_at,
                       GREATEST(0, CAST(FLOOR(EXTRACT(EPOCH FROM (
                           CAST(:referenceTime AS timestamp) - COALESCE(lo.last_outbound_at, fm.first_movement_at, i.updated_at)
                       )) / 86400) AS INTEGER)) AS days_since_last_outbound
                FROM public.inventories i
                JOIN public.product_variants v ON v.variant_id = i.variant_id
                JOIN public.products p ON p.product_id = v.product_id
                JOIN public.categories c ON c.category_id = p.category_id
                LEFT JOIN public.brands b ON b.brand_id = p.brand_id
                LEFT JOIN receipt_costs rc ON rc.variant_id = i.variant_id
                LEFT JOIN last_outbound lo ON lo.variant_id = i.variant_id
                LEFT JOIN first_movement fm ON fm.variant_id = i.variant_id
                WHERE (CAST(:warehouseCode AS VARCHAR) IS NULL OR UPPER(i.warehouse_code) = CAST(:warehouseCode AS VARCHAR))
                  AND (CAST(:categoryId AS UUID) IS NULL OR p.category_id = CAST(:categoryId AS UUID))
                  AND (CAST(:brandId AS UUID) IS NULL OR p.brand_id = CAST(:brandId AS UUID))
                  AND (CAST(:keyword AS VARCHAR) IS NULL
                       OR LOWER(v.sku) LIKE LOWER(CONCAT('%', CAST(:keyword AS VARCHAR), '%'))
                       OR LOWER(p.product_name) LIKE LOWER(CONCAT('%', CAST(:keyword AS VARCHAR), '%'))
                       OR LOWER(v.variant_name) LIKE LOWER(CONCAT('%', CAST(:keyword AS VARCHAR), '%')))
            ),
            valued AS (
                SELECT br.*,
                       ROUND(br.on_hand_qty * br.unit_cost, 2) AS on_hand_cost_value,
                       ROUND(br.reserved_qty * br.unit_cost, 2) AS reserved_cost_value,
                       ROUND(GREATEST(br.available_qty, 0) * br.unit_cost, 2) AS available_cost_value,
                       ROUND(br.on_hand_qty * COALESCE(br.selling_price, 0), 2) AS retail_value,
                       (br.on_hand_qty > 0 AND br.days_since_last_outbound >= :slowMovingDays) AS slow_moving
                FROM base_rows br
                WHERE (CAST(:stockStatus AS VARCHAR) IS NULL OR br.stock_status = CAST(:stockStatus AS VARCHAR))
            )
            """;

    @Query(value = BASE_CTE + """
            SELECT COUNT(*) AS totalSkuCount,
                   COUNT(*) FILTER (WHERE stock_status = 'IN_STOCK') AS inStockSkuCount,
                   COUNT(*) FILTER (WHERE stock_status = 'LOW_STOCK') AS lowStockSkuCount,
                   COUNT(*) FILTER (WHERE stock_status = 'OUT_OF_STOCK') AS outOfStockSkuCount,
                   COALESCE(SUM(on_hand_qty), 0) AS totalOnHandQty,
                   COALESCE(SUM(reserved_qty), 0) AS totalReservedQty,
                   COALESCE(SUM(GREATEST(available_qty, 0)), 0) AS totalAvailableQty,
                   COALESCE(SUM(on_hand_cost_value), 0) AS totalOnHandCostValue,
                   COALESCE(SUM(reserved_cost_value), 0) AS totalReservedCostValue,
                   COALESCE(SUM(available_cost_value), 0) AS totalAvailableCostValue,
                   COALESCE(SUM(retail_value), 0) AS totalRetailValue,
                   COUNT(*) FILTER (WHERE on_hand_qty > 0 AND unit_cost <= 0) AS unvaluedSkuCount,
                   COUNT(*) FILTER (WHERE on_hand_qty > 0 AND (selling_price IS NULL OR selling_price <= 0)) AS missingSellingPriceSkuCount,
                   COALESCE(SUM(on_hand_cost_value) FILTER (WHERE on_hand_qty > 0 AND variant_status <> 'ACTIVE'), 0) AS inactiveVariantCostValue,
                   COUNT(*) FILTER (WHERE slow_moving) AS slowMovingSkuCount,
                   COALESCE(SUM(on_hand_cost_value) FILTER (WHERE slow_moving), 0) AS slowMovingCostValue
            FROM valued
            """, nativeQuery = true)
    InventoryValuationSummaryProjection getSummary(
            @Param("warehouseCode") String warehouseCode,
            @Param("categoryId") UUID categoryId,
            @Param("brandId") UUID brandId,
            @Param("stockStatus") String stockStatus,
            @Param("costBasis") String costBasis,
            @Param("slowMovingDays") int slowMovingDays,
            @Param("keyword") String keyword,
            @Param("referenceTime") Instant referenceTime);

    @Query(value = BASE_CTE + """
            SELECT warehouse_code AS warehouseCode,
                   COUNT(*) AS skuCount,
                   COALESCE(SUM(on_hand_qty), 0) AS onHandQty,
                   COALESCE(SUM(on_hand_cost_value), 0) AS onHandCostValue,
                   COALESCE(SUM(retail_value), 0) AS retailValue
            FROM valued
            GROUP BY warehouse_code
            ORDER BY onHandCostValue DESC, warehouse_code ASC
            """, nativeQuery = true)
    List<WarehouseValuationProjection> getByWarehouse(
            @Param("warehouseCode") String warehouseCode,
            @Param("categoryId") UUID categoryId,
            @Param("brandId") UUID brandId,
            @Param("stockStatus") String stockStatus,
            @Param("costBasis") String costBasis,
            @Param("slowMovingDays") int slowMovingDays,
            @Param("keyword") String keyword,
            @Param("referenceTime") Instant referenceTime);

    @Query(value = BASE_CTE + """
            SELECT category_id AS categoryId,
                   category_code AS categoryCode,
                   category_name AS categoryName,
                   COUNT(*) AS skuCount,
                   COALESCE(SUM(on_hand_qty), 0) AS onHandQty,
                   COALESCE(SUM(on_hand_cost_value), 0) AS onHandCostValue,
                   COALESCE(SUM(retail_value), 0) AS retailValue
            FROM valued
            GROUP BY category_id, category_code, category_name
            ORDER BY onHandCostValue DESC, category_code ASC
            """, nativeQuery = true)
    List<CategoryValuationProjection> getByCategory(
            @Param("warehouseCode") String warehouseCode,
            @Param("categoryId") UUID categoryId,
            @Param("brandId") UUID brandId,
            @Param("stockStatus") String stockStatus,
            @Param("costBasis") String costBasis,
            @Param("slowMovingDays") int slowMovingDays,
            @Param("keyword") String keyword,
            @Param("referenceTime") Instant referenceTime);

    @Query(value = BASE_CTE + """
            SELECT brand_id AS brandId,
                   brand_code AS brandCode,
                   brand_name AS brandName,
                   COUNT(*) AS skuCount,
                   COALESCE(SUM(on_hand_qty), 0) AS onHandQty,
                   COALESCE(SUM(on_hand_cost_value), 0) AS onHandCostValue,
                   COALESCE(SUM(retail_value), 0) AS retailValue
            FROM valued
            GROUP BY brand_id, brand_code, brand_name
            ORDER BY onHandCostValue DESC, brandCode ASC
            """, nativeQuery = true)
    List<BrandValuationProjection> getByBrand(
            @Param("warehouseCode") String warehouseCode,
            @Param("categoryId") UUID categoryId,
            @Param("brandId") UUID brandId,
            @Param("stockStatus") String stockStatus,
            @Param("costBasis") String costBasis,
            @Param("slowMovingDays") int slowMovingDays,
            @Param("keyword") String keyword,
            @Param("referenceTime") Instant referenceTime);

    @Query(value = BASE_CTE + """
            SELECT COUNT(*)
            FROM valued
            WHERE (:onlyInStock = FALSE OR on_hand_qty > 0)
            """, nativeQuery = true)
    long countItems(
            @Param("warehouseCode") String warehouseCode,
            @Param("categoryId") UUID categoryId,
            @Param("brandId") UUID brandId,
            @Param("stockStatus") String stockStatus,
            @Param("costBasis") String costBasis,
            @Param("slowMovingDays") int slowMovingDays,
            @Param("onlyInStock") boolean onlyInStock,
            @Param("keyword") String keyword,
            @Param("referenceTime") Instant referenceTime);

    @Query(value = BASE_CTE + """
            SELECT inventory_id AS inventoryId,
                   variant_id AS variantId,
                   product_id AS productId,
                   sku AS sku,
                   product_name AS productName,
                   variant_name AS variantName,
                   color AS color,
                   size AS size,
                   unit AS unit,
                   category_name AS categoryName,
                   brand_name AS brandName,
                   warehouse_code AS warehouseCode,
                   variant_status AS variantStatus,
                   stock_status AS stockStatus,
                   on_hand_qty AS onHandQty,
                   reserved_qty AS reservedQty,
                   available_qty AS availableQty,
                   minimum_qty AS minimumQty,
                   unit_cost AS unitCost,
                   selling_price AS sellingPrice,
                   on_hand_cost_value AS onHandCostValue,
                   reserved_cost_value AS reservedCostValue,
                   available_cost_value AS availableCostValue,
                   retail_value AS retailValue,
                   last_outbound_at AS lastOutboundAt,
                   days_since_last_outbound AS daysSinceLastOutbound,
                   slow_moving AS slowMoving
            FROM valued
            WHERE (:onlyInStock = FALSE OR on_hand_qty > 0)
            ORDER BY
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'onHandCostValue' AND CAST(:direction AS VARCHAR) = 'ASC' THEN on_hand_cost_value END ASC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'onHandCostValue' AND CAST(:direction AS VARCHAR) = 'DESC' THEN on_hand_cost_value END DESC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'retailValue' AND CAST(:direction AS VARCHAR) = 'ASC' THEN retail_value END ASC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'retailValue' AND CAST(:direction AS VARCHAR) = 'DESC' THEN retail_value END DESC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'onHandQty' AND CAST(:direction AS VARCHAR) = 'ASC' THEN on_hand_qty END ASC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'onHandQty' AND CAST(:direction AS VARCHAR) = 'DESC' THEN on_hand_qty END DESC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'daysSinceLastOutbound' AND CAST(:direction AS VARCHAR) = 'ASC' THEN days_since_last_outbound END ASC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'daysSinceLastOutbound' AND CAST(:direction AS VARCHAR) = 'DESC' THEN days_since_last_outbound END DESC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'sku' AND CAST(:direction AS VARCHAR) = 'ASC' THEN sku END ASC,
                CASE WHEN CAST(:sortBy AS VARCHAR) = 'sku' AND CAST(:direction AS VARCHAR) = 'DESC' THEN sku END DESC,
                sku ASC,
                warehouse_code ASC
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<InventoryValuationItemProjection> getItems(
            @Param("warehouseCode") String warehouseCode,
            @Param("categoryId") UUID categoryId,
            @Param("brandId") UUID brandId,
            @Param("stockStatus") String stockStatus,
            @Param("costBasis") String costBasis,
            @Param("slowMovingDays") int slowMovingDays,
            @Param("onlyInStock") boolean onlyInStock,
            @Param("keyword") String keyword,
            @Param("referenceTime") Instant referenceTime,
            @Param("sortBy") String sortBy,
            @Param("direction") String direction,
            @Param("limit") int limit,
            @Param("offset") int offset);
}
