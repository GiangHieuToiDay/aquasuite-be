package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Kiểm chứng truy vấn báo cáo phân tích doanh thu trên schema Flyway PostgreSQL thật. */
@SpringBootTest
class RevenueReportPostgresIT extends PostgreSqlIntegrationTestSupport {
    @Autowired RevenueReportService revenueReportService;
    @Autowired JdbcTemplate jdbc;

    @Test
    void aggregatesConfirmedOrdersNormalizedChannelsUnbrandedAndSkuVariants() {
        String tag = "RV" + System.nanoTime();
        UUID actor = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID catSanitary = UUID.randomUUID();
        UUID brandToto = UUID.randomUUID();
        UUID prodToilet = UUID.randomUUID();
        UUID prodAccessory = UUID.randomUUID();
        UUID varWhite = UUID.randomUUID();
        UUID varBlack = UUID.randomUUID();
        UUID varUnbranded = UUID.randomUUID();

        jdbc.update("INSERT INTO users(id, username, email, password_hash, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                actor, tag + "-u", actor + "@example.invalid", "{disabled-test-account}");
        jdbc.update("INSERT INTO customers(customer_id, customer_code, customer_name, phone) VALUES (?, ?, 'Report Cust', ?)",
                customer, tag, "09" + String.format("%08d", Math.abs(System.nanoTime()) % 100000000L));

        jdbc.update("INSERT INTO categories(category_id, category_code, category_name, status) VALUES (?, ?, ?, 'ACTIVE')",
                catSanitary, "CAT" + Math.abs(tag.hashCode()), "Thiết bị phòng tắm " + tag);
        jdbc.update("INSERT INTO brands(brand_id, brand_code, brand_name, status) VALUES (?, ?, ?, 'ACTIVE')",
                brandToto, "BRD" + Math.abs(tag.hashCode()), "TOTO " + tag);

        jdbc.update("INSERT INTO products(product_id, product_code, category_id, brand_id, product_name, product_type, status) VALUES (?, ?, ?, ?, ?, 'NORMAL', 'ACTIVE')",
                prodToilet, tag + "-P1", catSanitary, brandToto, "Bồn cầu TOTO 1 khối");
        // Sản phẩm không gắn brand_id (NULL) để kiểm chứng LEFT JOIN brands
        jdbc.update("INSERT INTO products(product_id, product_code, category_id, brand_id, product_name, product_type, status) VALUES (?, ?, ?, NULL, ?, 'NORMAL', 'ACTIVE')",
                prodAccessory, tag + "-P2", catSanitary, "Phụ kiện không thương hiệu");

        jdbc.update("""
                INSERT INTO product_variants(variant_id, product_id, sku, variant_name, unit, color, size, cost_price, selling_price, status)
                VALUES (?, ?, ?, 'Bản trắng 305mm', 'Bộ', 'Trắng', '305mm', 600, 1000, 'ACTIVE'),
                       (?, ?, ?, 'Bản đen 400mm', 'Bộ', 'Đen nhám', '400mm', 700, 1200, 'ACTIVE'),
                       (?, ?, ?, 'Van xả tiêu chuẩn', 'Cái', 'Bạc', '20mm', 100, 200, 'ACTIVE')
                """,
                varWhite, prodToilet, tag + "-SKU-W",
                varBlack, prodToilet, tag + "-SKU-B",
                varUnbranded, prodAccessory, tag + "-SKU-U");

        // Đơn hợp lệ 1: kênh POS (phải gộp vào COUNTER), PROCESSING, 2031-03-01 23:30 +07:00
        UUID ord1 = insertOrder(tag + "-O1", customer, "POS", "RETAIL", "PROCESSING",
                "2031-03-01T23:30:00+07:00", "2200", "200", "2000");
        UUID oi1 = insertOrderItem(ord1, varWhite, "1", "1000", "0", "1000");
        insertOrderItem(ord1, varBlack, "1", "1200", "0", "1200");

        // Đơn hợp lệ 2: kênh ONLINE, PROJECT, COMPLETED, 2031-03-02 09:00 +07:00 (có SKU không brand)
        UUID ord2 = insertOrder(tag + "-O2", customer, "ONLINE", "PROJECT", "COMPLETED",
                "2031-03-02T09:00:00+07:00", "400", "0", "400");
        UUID oi3 = insertOrderItem(ord2, varUnbranded, "2", "200", "0", "400");

        // Các đơn KHÔNG được tính vào doanh thu: DRAFT, PENDING_CONFIRMATION, CANCELLED và đơn ngoài khoảng ngày
        UUID ordDraft = insertOrder(tag + "-OD", customer, "COUNTER", "RETAIL", "DRAFT",
                "2031-03-02T10:00:00+07:00", "9000", "0", "9000");
        insertOrderItem(ordDraft, varWhite, "9", "1000", "0", "9000");

        UUID ordPending = insertOrder(tag + "-OP", customer, "ONLINE", "RETAIL", "PENDING_CONFIRMATION",
                "2031-03-02T11:00:00+07:00", "8000", "0", "8000");
        insertOrderItem(ordPending, varWhite, "8", "1000", "0", "8000");

        UUID ordCancelled = insertOrder(tag + "-OC", customer, "COUNTER", "RETAIL", "CANCELLED",
                "2031-03-02T12:00:00+07:00", "7000", "0", "7000");
        insertOrderItem(ordCancelled, varWhite, "7", "1000", "0", "7000");

        insertOrder(tag + "-OUT", customer, "COUNTER", "RETAIL", "COMPLETED",
                "2031-03-03T00:10:00+07:00", "6000", "0", "6000");

        // Giao dịch thu và hoàn tiền đã xác minh
        jdbc.update("""
                INSERT INTO transactions(transaction_id, transaction_code, transaction_type, category, customer_id, order_id,
                                         amount, payment_method, transaction_date, status, created_by)
                VALUES (?, ?, 'RECEIPT', 'CUSTOMER_PAYMENT', ?, ?, 1500, 'CASH', ?, 'VERIFIED', ?),
                       (?, ?, 'EXPENSE', 'CUSTOMER_REFUND', ?, ?, 100, 'BANK_TRANSFER', ?, 'VERIFIED', ?)
                """,
                UUID.randomUUID(), tag + "-T1", customer, ord1, OffsetDateTime.parse("2031-03-02T10:00:00+07:00"), actor,
                UUID.randomUUID(), tag + "-T2", customer, ord1, OffsetDateTime.parse("2031-03-02T15:00:00+07:00"), actor);

        // Hóa đơn ISSUED và hóa đơn DRAFT (DRAFT không được tính)
        UUID invIssued = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO sales_invoices(invoice_id, invoice_code, order_id, customer_id, invoice_type, issue_date, issued_at,
                                           subtotal, discount_amount, tax_amount, total_amount, status, created_by)
                VALUES (?, ?, ?, ?, 'STORE', ?, ?, 1000, 0, 100, 1100, 'ISSUED', ?),
                       (?, ?, ?, ?, 'PROJECT', ?, NULL, 400, 0, 40, 440, 'DRAFT', ?)
                """,
                invIssued, tag + "-INV1", ord1, customer,
                OffsetDateTime.parse("2031-03-01T23:40:00+07:00"), OffsetDateTime.parse("2031-03-01T23:45:00+07:00"), actor,
                UUID.randomUUID(), tag + "-INV2", ord2, customer,
                OffsetDateTime.parse("2031-03-02T09:10:00+07:00"), actor);
        jdbc.update("""
                INSERT INTO sales_invoice_items(invoice_item_id, invoice_id, order_item_id, variant_id, description,
                                                quantity, unit_price, discount_amount, tax_rate, line_total)
                VALUES (?, ?, ?, ?, 'Bồn cầu trắng', 1, 1000, 0, 10, 1000)
                """, UUID.randomUUID(), invIssued, oi1, varWhite);

        // 1. Kiểm tra basis = ORDER, granularity = DAY, không filter
        RevenueReportResponse orderReport = revenueReportService.getRevenueReport(
                LocalDate.of(2031, 3, 1), LocalDate.of(2031, 3, 2),
                ReportGranularity.DAY, ReportRevenueBasis.ORDER, null, null, 10);

        assertThat(orderReport.summary().documentCount()).isEqualTo(2);
        assertThat(orderReport.summary().primaryRevenue()).isEqualByComparingTo("2400");
        assertThat(orderReport.summary().grossOrderSales()).isEqualByComparingTo("2600");
        assertThat(orderReport.summary().orderDiscountAmount()).isEqualByComparingTo("200");
        assertThat(orderReport.summary().invoicedRevenue()).isEqualByComparingTo("1100");
        assertThat(orderReport.summary().collectedCash()).isEqualByComparingTo("1500");
        assertThat(orderReport.summary().refundedCash()).isEqualByComparingTo("100");
        assertThat(orderReport.summary().netCash()).isEqualByComparingTo("1400");

        assertThat(orderReport.trend()).hasSize(2);
        assertThat(orderReport.trend().get(0).revenue()).isEqualByComparingTo("2000");
        assertThat(orderReport.trend().get(1).revenue()).isEqualByComparingTo("400");

        // Kênh POS đã chuẩn hóa thành COUNTER
        assertThat(orderReport.byChannel()).extracting(RevenueReportResponse.ChannelBreakdown::channel)
                .containsExactly("COUNTER", "ONLINE");
        // Thương hiệu gồm TOTO và nhóm UNBRANDED cho sản phẩm brand_id = NULL
        assertThat(orderReport.byBrand()).extracting(RevenueReportResponse.BrandBreakdown::brandCode)
                .contains("UNBRANDED");
        // Top SKU tách riêng 2 biến thể (Đen nhám 400mm > Trắng 305mm > Van xả)
        assertThat(orderReport.topProducts()).hasSize(3);
        assertThat(orderReport.topProducts().get(0).sku()).isEqualTo(tag + "-SKU-B");
        assertThat(orderReport.topProducts().get(0).color()).isEqualTo("Đen nhám");
        assertThat(orderReport.topProducts().get(0).size()).isEqualTo("400mm");
        assertThat(orderReport.topProducts().get(1).sku()).isEqualTo(tag + "-SKU-W");
        assertThat(orderReport.topProducts().get(1).color()).isEqualTo("Trắng");

        // 2. Kiểm tra cross-filter channel = COUNTER (chỉ lấy ord1) + granularity = WEEK
        RevenueReportResponse filtered = revenueReportService.getRevenueReport(
                LocalDate.of(2031, 3, 1), LocalDate.of(2031, 3, 2),
                ReportGranularity.WEEK, ReportRevenueBasis.ORDER, "COUNTER", "RETAIL", 5);
        assertThat(filtered.summary().documentCount()).isEqualTo(1);
        assertThat(filtered.summary().primaryRevenue()).isEqualByComparingTo("2000");
        assertThat(filtered.trend()).hasSize(1);

        // 3. Kiểm tra basis = INVOICE, granularity = MONTH
        RevenueReportResponse invoiceReport = revenueReportService.getRevenueReport(
                LocalDate.of(2031, 3, 1), LocalDate.of(2031, 3, 2),
                ReportGranularity.MONTH, ReportRevenueBasis.INVOICE, null, null, 5);
        assertThat(invoiceReport.summary().documentCount()).isEqualTo(1);
        assertThat(invoiceReport.summary().primaryRevenue()).isEqualByComparingTo("1100");
        assertThat(invoiceReport.topProducts()).hasSize(1);
        assertThat(invoiceReport.topProducts().get(0).sku()).isEqualTo(tag + "-SKU-W");
        assertThat(oi3).isNotNull();

        // 4. Kiểm tra xuất Excel và PDF từ dữ liệu PostgreSQL thật
        ExportedReportFile xlsx = revenueReportService.exportRevenueReport(
                LocalDate.of(2031, 3, 1), LocalDate.of(2031, 3, 2),
                ReportGranularity.DAY, ReportRevenueBasis.ORDER, null, null, 10, ReportExportFormat.XLSX);
        ExportedReportFile pdf = revenueReportService.exportRevenueReport(
                LocalDate.of(2031, 3, 1), LocalDate.of(2031, 3, 2),
                ReportGranularity.DAY, ReportRevenueBasis.ORDER, null, null, 10, ReportExportFormat.PDF);
        assertThat(xlsx.fileName()).endsWith(".xlsx");
        assertThat(xlsx.bytes().length).isGreaterThan(1000);
        assertThat(pdf.fileName()).endsWith(".pdf");
        assertThat(pdf.bytes().length).isGreaterThan(1000);
    }

    private UUID insertOrder(
            String code, UUID customer, String channel, String orderType, String status,
            String at, String subtotal, String discount, String total) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders(order_id, order_code, customer_id, order_channel, order_type, order_status,
                                   payment_status, order_date, subtotal, discount_amount, total_amount)
                VALUES (?, ?, ?, ?, ?, ?, 'UNPAID', ?, ?, ?, ?)
                """,
                id, code, customer, channel, orderType, status, OffsetDateTime.parse(at),
                new BigDecimal(subtotal), new BigDecimal(discount), new BigDecimal(total));
        return id;
    }

    private UUID insertOrderItem(
            UUID orderId, UUID variantId, String qty, String unitPrice, String discount, String lineTotal) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO order_items(order_item_id, order_id, variant_id, quantity, unit_price, discount_amount, line_total)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                id, orderId, variantId, new BigDecimal(qty), new BigDecimal(unitPrice),
                new BigDecimal(discount), new BigDecimal(lineTotal));
        return id;
    }
}
