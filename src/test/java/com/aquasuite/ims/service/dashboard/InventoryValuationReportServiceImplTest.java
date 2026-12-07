package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.repository.dashboard.InventoryValuationReportRepository;
import com.aquasuite.ims.repository.dashboard.projection.BrandValuationProjection;
import com.aquasuite.ims.repository.dashboard.projection.CategoryValuationProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryValuationItemProjection;
import com.aquasuite.ims.repository.dashboard.projection.InventoryValuationSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.WarehouseValuationProjection;
import com.aquasuite.ims.service.dashboard.export.InventoryValuationReportExporter;
import com.aquasuite.ims.service.dashboard.impl.InventoryValuationReportServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryValuationReportServiceImplTest {

    @Mock private InventoryValuationReportRepository repository;
    @Mock private InventoryValuationReportExporter exporter;
    @InjectMocks private InventoryValuationReportServiceImpl service;

    @Test
    void computesSummaryMarginsSharesAndPaginationWithDefaultFilters() {
        UUID catId = UUID.randomUUID();
        UUID brandId = UUID.randomUUID();
        UUID invId = UUID.randomUUID();
        UUID varId = UUID.randomUUID();
        UUID prodId = UUID.randomUUID();
        Instant lastOut = Instant.parse("2026-08-01T00:00:00Z");

        when(repository.getSummary(eq("WH_MAIN"), eq(null), eq(null), eq(null),
                eq("CATALOG_COST"), eq(90), eq("TOTO"), any()))
                .thenReturn(summary(4, 2, 1, 1, bd("20"), bd("4"), bd("16"),
                        bd("1500"), bd("300"), bd("1200"), bd("2000"),
                        1, 1, bd("250"), 1, bd("500")));
        when(repository.getByWarehouse(eq("WH_MAIN"), eq(null), eq(null), eq(null),
                eq("CATALOG_COST"), eq(90), eq("TOTO"), any()))
                .thenReturn(List.of(warehouse("WH_MAIN", 4, bd("20"), bd("1500"), bd("2000"))));
        when(repository.getByCategory(eq("WH_MAIN"), eq(null), eq(null), eq(null),
                eq("CATALOG_COST"), eq(90), eq("TOTO"), any()))
                .thenReturn(List.of(category(catId, "502", "Bồn cầu", 4, bd("20"), bd("1500"), bd("2000"))));
        when(repository.getByBrand(eq("WH_MAIN"), eq(null), eq(null), eq(null),
                eq("CATALOG_COST"), eq(90), eq("TOTO"), any()))
                .thenReturn(List.of(
                        brand(brandId, "TOTO", "TOTO", 3, bd("15"), bd("1200"), bd("1600")),
                        brand(null, "UNBRANDED", "Không xác định", 1, bd("5"), bd("300"), bd("400"))));
        when(repository.countItems(eq("WH_MAIN"), eq(null), eq(null), eq(null),
                eq("CATALOG_COST"), eq(90), eq(true), eq("TOTO"), any()))
                .thenReturn(21L);
        when(repository.getItems(eq("WH_MAIN"), eq(null), eq(null), eq(null),
                eq("CATALOG_COST"), eq(90), eq(true), eq("TOTO"), any(),
                eq("onHandCostValue"), eq("DESC"), eq(20), eq(0)))
                .thenReturn(List.of(item(invId, varId, prodId, "SKU-1", "Bồn cầu", "Trắng",
                        "Trắng", "305mm", "Bộ", "Bồn cầu", "TOTO", "WH_MAIN", "ACTIVE", "IN_STOCK",
                        bd("10"), bd("2"), bd("8"), bd("2"), bd("100"), bd("150"),
                        bd("1000"), bd("200"), bd("800"), bd("1500"), lastOut, 100, true)));

        InventoryValuationReportResponse result = service.getInventoryValuationReport(
                " wh_main ", null, null, null, null, null, null, " TOTO ", null, null, null, null);

        assertEquals("WH_MAIN", result.filters().warehouseCode());
        assertEquals(InventoryCostBasis.CATALOG_COST, result.filters().costBasis());
        assertEquals(90, result.filters().slowMovingDays());
        assertTrue(result.filters().onlyInStock());
        assertEquals(bd("500"), result.summary().potentialGrossProfit());
        assertEquals(new BigDecimal("25.00"), result.summary().potentialGrossMarginPercent());
        assertEquals(new BigDecimal("80.00"), result.byBrand().get(0).sharePercent());
        assertEquals(new BigDecimal("20.00"), result.byBrand().get(1).sharePercent());

        assertEquals(21L, result.items().totalElements());
        assertEquals(2, result.items().totalPages());
        assertEquals(1, result.items().content().size());
        assertEquals(bd("500"), result.items().content().get(0).potentialGrossProfit());
        assertTrue(result.items().content().get(0).slowMoving());
    }

    @Test
    void defaultsOnlyInStockToFalseWhenFilteringOutOfStockAndSkipsQueryWhenPagePastEnd() {
        when(repository.getSummary(eq(null), eq(null), eq(null), eq("OUT_OF_STOCK"),
                eq("WEIGHTED_RECEIPT_COST"), eq(60), eq(null), any()))
                .thenReturn(null);
        when(repository.getByWarehouse(any(), any(), any(), any(), any(), eq(60), any(), any())).thenReturn(List.of());
        when(repository.getByCategory(any(), any(), any(), any(), any(), eq(60), any(), any())).thenReturn(List.of());
        when(repository.getByBrand(any(), any(), any(), any(), any(), eq(60), any(), any())).thenReturn(List.of());
        when(repository.countItems(eq(null), eq(null), eq(null), eq("OUT_OF_STOCK"),
                eq("WEIGHTED_RECEIPT_COST"), eq(60), eq(false), eq(null), any()))
                .thenReturn(5L);

        InventoryValuationReportResponse result = service.getInventoryValuationReport(
                null, null, null, InventoryStockStatus.OUT_OF_STOCK,
                InventoryCostBasis.WEIGHTED_RECEIPT_COST, 60, null, null, "sku", "asc", 2, 10);

        assertFalse(result.filters().onlyInStock());
        assertEquals("ASC", result.filters().direction());
        assertEquals(0, result.items().content().size());
        assertEquals(1, result.items().totalPages());
        verify(repository, never()).getItems(any(), any(), any(), any(), any(), eq(60), eq(false),
                any(), any(), any(), any(), eq(10), eq(20));
    }

    @Test
    void rejectsInvalidParameters() {
        assertThrows(AppException.class, () -> service.getInventoryValuationReport(
                null, null, null, null, null, 0, null, null, null, null, null, null));
        assertThrows(AppException.class, () -> service.getInventoryValuationReport(
                null, null, null, null, null, 366, null, null, null, null, null, null));
        assertThrows(AppException.class, () -> service.getInventoryValuationReport(
                null, null, null, null, null, null, null, null, "invalidField", null, null, null));
        assertThrows(AppException.class, () -> service.getInventoryValuationReport(
                null, null, null, null, null, null, null, null, null, "SIDEWAYS", null, null));
        assertThrows(AppException.class, () -> service.getInventoryValuationReport(
                null, null, null, null, null, null, null, null, null, null, -1, null));
        assertThrows(AppException.class, () -> service.getInventoryValuationReport(
                null, null, null, null, null, null, null, null, null, null, 0, 101));
        verifyNoInteractions(repository);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private static InventoryValuationSummaryProjection summary(
            long total, long inStock, long lowStock, long outOfStock,
            BigDecimal onHandQty, BigDecimal reservedQty, BigDecimal availQty,
            BigDecimal onHandCost, BigDecimal reservedCost, BigDecimal availCost, BigDecimal retail,
            long unvalued, long missingSelling, BigDecimal inactiveCost, long slowCount, BigDecimal slowCost) {
        return new InventoryValuationSummaryProjection() {
            @Override public long getTotalSkuCount() { return total; }
            @Override public long getInStockSkuCount() { return inStock; }
            @Override public long getLowStockSkuCount() { return lowStock; }
            @Override public long getOutOfStockSkuCount() { return outOfStock; }
            @Override public BigDecimal getTotalOnHandQty() { return onHandQty; }
            @Override public BigDecimal getTotalReservedQty() { return reservedQty; }
            @Override public BigDecimal getTotalAvailableQty() { return availQty; }
            @Override public BigDecimal getTotalOnHandCostValue() { return onHandCost; }
            @Override public BigDecimal getTotalReservedCostValue() { return reservedCost; }
            @Override public BigDecimal getTotalAvailableCostValue() { return availCost; }
            @Override public BigDecimal getTotalRetailValue() { return retail; }
            @Override public long getUnvaluedSkuCount() { return unvalued; }
            @Override public long getMissingSellingPriceSkuCount() { return missingSelling; }
            @Override public BigDecimal getInactiveVariantCostValue() { return inactiveCost; }
            @Override public long getSlowMovingSkuCount() { return slowCount; }
            @Override public BigDecimal getSlowMovingCostValue() { return slowCost; }
        };
    }

    private static WarehouseValuationProjection warehouse(
            String code, long count, BigDecimal qty, BigDecimal cost, BigDecimal retail) {
        return new WarehouseValuationProjection() {
            @Override public String getWarehouseCode() { return code; }
            @Override public long getSkuCount() { return count; }
            @Override public BigDecimal getOnHandQty() { return qty; }
            @Override public BigDecimal getOnHandCostValue() { return cost; }
            @Override public BigDecimal getRetailValue() { return retail; }
        };
    }

    private static CategoryValuationProjection category(
            UUID id, String code, String name, long count, BigDecimal qty, BigDecimal cost, BigDecimal retail) {
        return new CategoryValuationProjection() {
            @Override public UUID getCategoryId() { return id; }
            @Override public String getCategoryCode() { return code; }
            @Override public String getCategoryName() { return name; }
            @Override public long getSkuCount() { return count; }
            @Override public BigDecimal getOnHandQty() { return qty; }
            @Override public BigDecimal getOnHandCostValue() { return cost; }
            @Override public BigDecimal getRetailValue() { return retail; }
        };
    }

    private static BrandValuationProjection brand(
            UUID id, String code, String name, long count, BigDecimal qty, BigDecimal cost, BigDecimal retail) {
        return new BrandValuationProjection() {
            @Override public UUID getBrandId() { return id; }
            @Override public String getBrandCode() { return code; }
            @Override public String getBrandName() { return name; }
            @Override public long getSkuCount() { return count; }
            @Override public BigDecimal getOnHandQty() { return qty; }
            @Override public BigDecimal getOnHandCostValue() { return cost; }
            @Override public BigDecimal getRetailValue() { return retail; }
        };
    }

    private static InventoryValuationItemProjection item(
            UUID invId, UUID varId, UUID prodId, String sku, String prodName, String varName,
            String color, String size, String unit, String catName, String brandName, String wh,
            String varStatus, String stockStatus, BigDecimal onHand, BigDecimal reserved,
            BigDecimal avail, BigDecimal min, BigDecimal cost, BigDecimal sell,
            BigDecimal onHandVal, BigDecimal resVal, BigDecimal availVal, BigDecimal retailVal,
            Instant lastOut, int days, boolean slow) {
        return new InventoryValuationItemProjection() {
            @Override public UUID getInventoryId() { return invId; }
            @Override public UUID getVariantId() { return varId; }
            @Override public UUID getProductId() { return prodId; }
            @Override public String getSku() { return sku; }
            @Override public String getProductName() { return prodName; }
            @Override public String getVariantName() { return varName; }
            @Override public String getColor() { return color; }
            @Override public String getSize() { return size; }
            @Override public String getUnit() { return unit; }
            @Override public String getCategoryName() { return catName; }
            @Override public String getBrandName() { return brandName; }
            @Override public String getWarehouseCode() { return wh; }
            @Override public String getVariantStatus() { return varStatus; }
            @Override public String getStockStatus() { return stockStatus; }
            @Override public BigDecimal getOnHandQty() { return onHand; }
            @Override public BigDecimal getReservedQty() { return reserved; }
            @Override public BigDecimal getAvailableQty() { return avail; }
            @Override public BigDecimal getMinimumQty() { return min; }
            @Override public BigDecimal getUnitCost() { return cost; }
            @Override public BigDecimal getSellingPrice() { return sell; }
            @Override public BigDecimal getOnHandCostValue() { return onHandVal; }
            @Override public BigDecimal getReservedCostValue() { return resVal; }
            @Override public BigDecimal getAvailableCostValue() { return availVal; }
            @Override public BigDecimal getRetailValue() { return retailVal; }
            @Override public Instant getLastOutboundAt() { return lastOut; }
            @Override public int getDaysSinceLastOutbound() { return days; }
            @Override public boolean getSlowMoving() { return slow; }
        };
    }
}
