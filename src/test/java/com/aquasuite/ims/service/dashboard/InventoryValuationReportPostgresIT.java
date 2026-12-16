package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Kiểm chứng truy vấn báo cáo định giá tồn kho trên schema Flyway PostgreSQL thật. */
@SpringBootTest
class InventoryValuationReportPostgresIT extends PostgreSqlIntegrationTestSupport {
    @Autowired InventoryValuationReportService service;
    @Autowired JdbcTemplate jdbc;

    @Test
    void computesCatalogAndWeightedReceiptValuationSlowMovingAndDataQualityAlerts() {
        String tag = "IV" + Math.abs(System.nanoTime());
        String whCode = "WH_" + tag.substring(0, Math.min(tag.length(), 14));
        UUID actor = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID brandId = UUID.randomUUID();
        UUID supplierId = UUID.randomUUID();
        UUID prodBranded = UUID.randomUUID();
        UUID prodUnbranded = UUID.randomUUID();
        UUID varActive = UUID.randomUUID();
        UUID varSlowInactive = UUID.randomUUID();
        UUID varUnvalued = UUID.randomUUID();
        UUID varOutOfStock = UUID.randomUUID();

        jdbc.update("INSERT INTO users(id, username, email, password_hash, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                actor, tag + "-u", actor + "@example.invalid", "{disabled-test-account}");
        jdbc.update("INSERT INTO categories(category_id, category_code, category_name, status) VALUES (?, ?, ?, 'ACTIVE')",
                categoryId, "CAT" + Math.abs(tag.hashCode()), "Sen vòi " + tag);
        jdbc.update("INSERT INTO brands(brand_id, brand_code, brand_name, status) VALUES (?, ?, ?, 'ACTIVE')",
                brandId, "BRD" + Math.abs(tag.hashCode()), "INAX " + tag);
        jdbc.update("""
                INSERT INTO suppliers(supplier_id, supplier_code, supplier_name, status, created_at, updated_at)
                VALUES (?, ?, 'NCC Test', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, supplierId, "SUP-" + tag);

        jdbc.update("INSERT INTO products(product_id, product_code, category_id, brand_id, product_name, product_type, status) VALUES (?, ?, ?, ?, ?, 'NORMAL', 'ACTIVE')",
                prodBranded, tag + "-P1", categoryId, brandId, "Sen tắm cây INAX");
        jdbc.update("INSERT INTO products(product_id, product_code, category_id, brand_id, product_name, product_type, status) VALUES (?, ?, ?, NULL, ?, 'NORMAL', 'ACTIVE')",
                prodUnbranded, tag + "-P2", categoryId, "Phụ kiện vòi không hãng");

        // 1) ACTIVE, có giá vốn 100, giá bán 300; sau này có GRN CONFIRMED bình quân = 180
        // 2) INACTIVE, tồn thấp, giá vốn 50, selling_price NULL, xuất kho gần nhất 120 ngày trước (slow-moving)
        // 3) ACTIVE, brand_id NULL, giá vốn 0 (unvalued), giá bán 100
        // 4) ACTIVE, hết hàng (on_hand = 0)
        jdbc.update("""
                INSERT INTO product_variants(variant_id, product_id, sku, variant_name, unit, color, size, cost_price, selling_price, status)
                VALUES (?, ?, ?, 'Bản Chrome', 'Bộ', 'Chrome', '110cm', 100, 300, 'ACTIVE'),
                       (?, ?, ?, 'Bản Cũ', 'Bộ', 'Đen', '100cm', 50, NULL, 'INACTIVE'),
                       (?, ?, ?, 'Dây cấp 50cm', 'Cái', 'Bạc', '50cm', 0, 100, 'ACTIVE'),
                       (?, ?, ?, 'Đầu vòi hết hàng', 'Cái', 'Chrome', '20mm', 80, 120, 'ACTIVE')
                """,
                varActive, prodBranded, tag + "-SKU-1",
                varSlowInactive, prodBranded, tag + "-SKU-2",
                varUnvalued, prodUnbranded, tag + "-SKU-3",
                varOutOfStock, prodBranded, tag + "-SKU-4");

        UUID inv1 = UUID.randomUUID();
        UUID inv2 = UUID.randomUUID();
        UUID inv3 = UUID.randomUUID();
        UUID inv4 = UUID.randomUUID();
        Timestamp recent = Timestamp.from(Instant.now().minus(5, ChronoUnit.DAYS));
        Timestamp old = Timestamp.from(Instant.now().minus(120, ChronoUnit.DAYS));

        jdbc.update("""
                INSERT INTO inventories(inventory_id, variant_id, warehouse_code, on_hand_qty, reserved_qty, minimum_qty, updated_at)
                VALUES (?, ?, ?, 10, 2, 3, ?),
                       (?, ?, ?, 5, 0, 5, ?),
                       (?, ?, ?, 4, 0, 1, ?),
                       (?, ?, ?, 0, 0, 2, ?)
                """,
                inv1, varActive, whCode, recent,
                inv2, varSlowInactive, whCode, old,
                inv3, varUnvalued, whCode, recent,
                inv4, varOutOfStock, whCode, recent);

        // Thẻ kho: varActive xuất 5 ngày trước (không chậm), varSlowInactive xuất 120 ngày trước (chậm)
        jdbc.update("""
                INSERT INTO stock_movements(movement_id, inventory_id, variant_id, movement_type, quantity, balance_after, reference_type, created_at)
                VALUES (?, ?, ?, 'STOCK_DISPATCH', -1, 10, 'DELIVERY', ?),
                       (?, ?, ?, 'STOCK_DISPATCH', -1, 5, 'DELIVERY', ?)
                """,
                UUID.randomUUID(), inv1, varActive, recent,
                UUID.randomUUID(), inv2, varSlowInactive, old);

        // PO + 2 phiếu nhập CONFIRMED cho varActive: 4 * 150 + 6 * 200 = 1800 / 10 = 180.00
        // + 1 phiếu nhập DRAFT giá 999 (không được tính vào weighted cost)
        UUID poId = UUID.randomUUID();
        UUID poItemId = UUID.randomUUID();
        UUID gr1 = UUID.randomUUID();
        UUID gr2 = UUID.randomUUID();
        UUID grDraft = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO purchase_orders(purchase_order_id, po_code, supplier_id, warehouse_code, status, order_date, total_amount, created_by)
                VALUES (?, ?, ?, ?, 'CONFIRMED', ?, 1800, ?)
                """, poId, "PO-" + tag, supplierId, whCode, LocalDate.now(), actor);
        jdbc.update("""
                INSERT INTO purchase_order_items(purchase_order_item_id, purchase_order_id, variant_id, unit, quantity_ordered, quantity_received, unit_cost, line_total)
                VALUES (?, ?, ?, 'Bộ', 10, 10, 180, 1800)
                """, poItemId, poId, varActive);
        jdbc.update("""
                INSERT INTO goods_receipts(goods_receipt_id, receipt_code, purchase_order_id, status, receipt_date, total_amount, created_by)
                VALUES (?, ?, ?, 'CONFIRMED', ?, 600, ?),
                       (?, ?, ?, 'CONFIRMED', ?, 1200, ?),
                       (?, ?, ?, 'DRAFT', ?, 999, ?)
                """,
                gr1, "GR1-" + tag, poId, LocalDate.now(), actor,
                gr2, "GR2-" + tag, poId, LocalDate.now(), actor,
                grDraft, "GRD-" + tag, poId, LocalDate.now(), actor);
        jdbc.update("""
                INSERT INTO goods_receipt_items(goods_receipt_item_id, goods_receipt_id, purchase_order_item_id, variant_id, unit, quantity, unit_cost, line_total)
                VALUES (?, ?, ?, ?, 'Bộ', 4, 150, 600),
                       (?, ?, ?, ?, 'Bộ', 6, 200, 1200),
                       (?, ?, ?, ?, 'Bộ', 1, 999, 999)
                """,
                UUID.randomUUID(), gr1, poItemId, varActive,
                UUID.randomUUID(), gr2, poItemId, varActive,
                UUID.randomUUID(), grDraft, poItemId, varActive);

        // 1. Kiểm tra chế độ CATALOG_COST (lọc riêng kho whCode để cách ly khỏi seed data)
        InventoryValuationReportResponse catalogReport = service.getInventoryValuationReport(
                whCode, null, null, null, InventoryCostBasis.CATALOG_COST, 90, true, null,
                "onHandCostValue", "desc", 0, 20);

        // Tổng tồn: 10 + 5 + 4 + 0 = 19; vốn catalog = 10*100 + 5*50 + 4*0 = 1250
        // Vốn giữ = 2*100 = 200; vốn khả dụng = 8*100 + 5*50 + 4*0 = 1050; bán lẻ = 10*300 + 5*0 + 4*100 = 3400
        assertThat(catalogReport.summary().totalSkuCount()).isEqualTo(4);
        assertThat(catalogReport.summary().inStockSkuCount()).isEqualTo(2);
        assertThat(catalogReport.summary().lowStockSkuCount()).isEqualTo(1);
        assertThat(catalogReport.summary().outOfStockSkuCount()).isEqualTo(1);
        assertThat(catalogReport.summary().totalOnHandQty()).isEqualByComparingTo("19");
        assertThat(catalogReport.summary().totalOnHandCostValue()).isEqualByComparingTo("1250");
        assertThat(catalogReport.summary().totalReservedCostValue()).isEqualByComparingTo("200");
        assertThat(catalogReport.summary().totalAvailableCostValue()).isEqualByComparingTo("1050");
        assertThat(catalogReport.summary().totalRetailValue()).isEqualByComparingTo("3400");
        assertThat(catalogReport.summary().potentialGrossProfit()).isEqualByComparingTo("2150");
        assertThat(catalogReport.summary().unvaluedSkuCount()).isEqualTo(1);
        assertThat(catalogReport.summary().missingSellingPriceSkuCount()).isEqualTo(1);
        assertThat(catalogReport.summary().inactiveVariantCostValue()).isEqualByComparingTo("250");
        assertThat(catalogReport.summary().slowMovingSkuCount()).isEqualTo(1);
        assertThat(catalogReport.summary().slowMovingCostValue()).isEqualByComparingTo("250");

        // Brand breakdown phải chứa cả thương hiệu INAX và nhóm UNBRANDED
        assertThat(catalogReport.byBrand()).extracting(InventoryValuationReportResponse.BrandValuation::brandCode)
                .contains("UNBRANDED");
        // onlyInStock = true nên chỉ có 3 dòng (loại varOutOfStock)
        assertThat(catalogReport.items().totalElements()).isEqualTo(3);
        assertThat(catalogReport.items().content().get(0).sku()).isEqualTo(tag + "-SKU-1");
        assertThat(catalogReport.items().content().get(1).slowMoving()).isTrue();
        assertThat(catalogReport.items().content().get(1).daysSinceLastOutbound()).isGreaterThanOrEqualTo(119);

        // 2. Kiểm tra chế độ WEIGHTED_RECEIPT_COST: varActive chuyển từ 100 -> 180 (vốn tăng +800 thành 2050)
        // varSlowInactive không có GRN -> fallback về catalog cost 50
        InventoryValuationReportResponse receiptReport = service.getInventoryValuationReport(
                whCode, null, null, null, InventoryCostBasis.WEIGHTED_RECEIPT_COST, 90, true, null,
                "daysSinceLastOutbound", "desc", 0, 20);

        assertThat(receiptReport.summary().totalOnHandCostValue()).isEqualByComparingTo("2050");
        assertThat(receiptReport.summary().totalReservedCostValue()).isEqualByComparingTo("360");
        assertThat(receiptReport.summary().totalAvailableCostValue()).isEqualByComparingTo("1690");
        assertThat(receiptReport.items().content().get(0).sku()).isEqualTo(tag + "-SKU-2");

        // 3. Kiểm tra lọc OUT_OF_STOCK với onlyInStock = null (phải tự bật false để trả về varOutOfStock)
        InventoryValuationReportResponse outReport = service.getInventoryValuationReport(
                whCode, categoryId, brandId, InventoryStockStatus.OUT_OF_STOCK,
                InventoryCostBasis.CATALOG_COST, 90, null, "hết hàng", "sku", "asc", 0, 10);

        assertThat(outReport.filters().onlyInStock()).isFalse();
        assertThat(outReport.items().totalElements()).isEqualTo(1);
        assertThat(outReport.items().content().get(0).sku()).isEqualTo(tag + "-SKU-4");

        // 4. Kiểm tra xuất Excel và PDF từ dữ liệu PostgreSQL thật
        ExportedReportFile xlsx = service.exportInventoryValuationReport(
                whCode, null, null, null, InventoryCostBasis.WEIGHTED_RECEIPT_COST, 90, true, null,
                "onHandCostValue", "desc", ReportExportFormat.XLSX);
        ExportedReportFile pdf = service.exportInventoryValuationReport(
                whCode, null, null, null, InventoryCostBasis.WEIGHTED_RECEIPT_COST, 90, true, null,
                "onHandCostValue", "desc", ReportExportFormat.PDF);
        assertThat(xlsx.fileName()).endsWith(".xlsx");
        assertThat(xlsx.bytes().length).isGreaterThan(1000);
        assertThat(pdf.fileName()).endsWith(".pdf");
        assertThat(pdf.bytes().length).isGreaterThan(1000);
    }
}
