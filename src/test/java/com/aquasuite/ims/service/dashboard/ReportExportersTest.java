package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.service.dashboard.export.InventoryValuationReportExporter;
import com.aquasuite.ims.service.dashboard.export.ReportExcelSupport;
import com.aquasuite.ims.service.dashboard.export.RevenueReportExporter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReportExportersTest {

    private final RevenueReportExporter revenueExporter = new RevenueReportExporter();
    private final InventoryValuationReportExporter inventoryExporter = new InventoryValuationReportExporter();

    @Test
    void parsesExportFormatsCaseInsensitivelyAndRejectsUnsupportedFormat() {
        assertThat(ReportExportFormat.parse(null)).isEqualTo(ReportExportFormat.XLSX);
        assertThat(ReportExportFormat.parse("xlsx")).isEqualTo(ReportExportFormat.XLSX);
        assertThat(ReportExportFormat.parse("EXCEL")).isEqualTo(ReportExportFormat.XLSX);
        assertThat(ReportExportFormat.parse("pdf")).isEqualTo(ReportExportFormat.PDF);
        assertThat(ReportExportFormat.parse("PDF")).isEqualTo(ReportExportFormat.PDF);
        assertThrows(AppException.class, () -> ReportExportFormat.parse("csv"));
    }

    @Test
    void exportsRevenueReportToExcelWithBrandHeaderFourSheetsAndFormulaSanitization() throws Exception {
        ExportedReportFile file = revenueExporter.export(sampleRevenueReport(), ReportExportFormat.XLSX);

        assertThat(file.fileName()).isEqualTo("bao-cao-doanh-thu-20261101-20261130.xlsx");
        assertThat(file.contentType()).isEqualTo(ReportExportFormat.XLSX.contentType());
        assertThat(file.bytes()).isNotEmpty();

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(file.bytes()))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(4);
            assertThat(wb.getSheetName(0)).isEqualTo("Tong_quan");
            assertThat(wb.getSheetName(1)).isEqualTo("Xu_huong");
            assertThat(wb.getSheetName(2)).isEqualTo("Danh_muc_Thuong_hieu");
            assertThat(wb.getSheetName(3)).isEqualTo("Top_SKU");

            assertThat(wb.getSheet("Tong_quan").getRow(0).getCell(0).getStringCellValue())
                    .isEqualTo(ReportExcelSupport.BRAND_HEADER);
            // Formula injection guard: "=SUM(A1)" phải bị prefix dấu nháy đơn
            assertThat(wb.getSheet("Top_SKU").getRow(5).getCell(2).getStringCellValue())
                    .isEqualTo("'=MaliciousProduct");
            assertThat(wb.getSheet("Top_SKU").getRow(5).getCell(9).getNumericCellValue())
                    .isEqualTo(3500000.0);
        }
    }

    @Test
    void exportsRevenueReportToValidVietnamesePdf() throws Exception {
        ExportedReportFile file = revenueExporter.export(sampleRevenueReport(), ReportExportFormat.PDF);

        assertThat(file.fileName()).isEqualTo("bao-cao-doanh-thu-20261101-20261130.pdf");
        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(new String(file.bytes(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        try (PdfReader reader = new PdfReader(file.bytes())) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void exportsInventoryValuationToExcelAndLandscapeTop50Pdf() throws Exception {
        InventoryValuationReportResponse report = sampleInventoryReport();

        ExportedReportFile xlsx = inventoryExporter.export(report, ReportExportFormat.XLSX);
        assertThat(xlsx.fileName()).isEqualTo("bao-cao-dinh-gia-ton-kho-20261130.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx.bytes()))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(2);
            assertThat(wb.getSheetName(0)).isEqualTo("Tong_quan");
            assertThat(wb.getSheetName(1)).isEqualTo("Chi_tiet_SKU");
            assertThat(wb.getSheet("Tong_quan").getRow(0).getCell(0).getStringCellValue())
                    .isEqualTo(ReportExcelSupport.BRAND_HEADER);
            assertThat(wb.getSheet("Chi_tiet_SKU").getRow(5).getCell(1).getStringCellValue())
                    .isEqualTo("SKU-TOTO-01");
            assertThat(wb.getSheet("Chi_tiet_SKU").getRow(5).getCell(15).getNumericCellValue())
                    .isEqualTo(10000000.0);
        }

        ExportedReportFile pdf = inventoryExporter.export(report, ReportExportFormat.PDF);
        assertThat(pdf.fileName()).isEqualTo("bao-cao-dinh-gia-ton-kho-20261130.pdf");
        assertThat(new String(pdf.bytes(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PdfReader reader = new PdfReader(pdf.bytes())) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            // A4 ngang (PageSize.A4.rotate()): chiều rộng hiển thị > chiều cao
            var pageSize = reader.getPageSizeWithRotation(1);
            assertThat(pageSize.getWidth()).isGreaterThan(pageSize.getHeight());
        }
    }

    private static RevenueReportResponse sampleRevenueReport() {
        return new RevenueReportResponse(
                new RevenueReportResponse.Period(
                        LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                        LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 31),
                        ReportGranularity.DAY, ReportRevenueBasis.ORDER),
                new RevenueReportResponse.Filters(null, null, 10),
                new RevenueReportResponse.Summary(
                        5, 4, new BigDecimal("25.00"),
                        new BigDecimal("5000000"), new BigDecimal("4000000"), new BigDecimal("25.00"),
                        new BigDecimal("1000000.00"), new BigDecimal("1000000.00"),
                        5, new BigDecimal("5200000"), new BigDecimal("200000"), new BigDecimal("5000000"),
                        3, new BigDecimal("3000000"), new BigDecimal("300000"), new BigDecimal("3300000"),
                        new BigDecimal("4500000"), new BigDecimal("100000"), new BigDecimal("4400000"),
                        new BigDecimal("3800000")),
                List.of(new RevenueReportResponse.TrendPoint(
                        LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 1), "2026-11-01",
                        2, new BigDecimal("2000000"), new BigDecimal("1100000"),
                        new BigDecimal("1500000"), BigDecimal.ZERO)),
                List.of(new RevenueReportResponse.ChannelBreakdown(
                        "COUNTER", 5, new BigDecimal("5000000"), new BigDecimal("100.00"), new BigDecimal("1000000.00"))),
                List.of(new RevenueReportResponse.OrderTypeBreakdown(
                        "RETAIL", 5, new BigDecimal("5000000"), new BigDecimal("100.00"), new BigDecimal("1000000.00"))),
                List.of(new RevenueReportResponse.CategoryBreakdown(
                        UUID.randomUUID(), "502", "Bồn cầu", 5, BigDecimal.TEN,
                        new BigDecimal("5000000"), new BigDecimal("100.00"))),
                List.of(new RevenueReportResponse.BrandBreakdown(
                        UUID.randomUUID(), "TOTO", "TOTO", 5, BigDecimal.TEN,
                        new BigDecimal("5000000"), new BigDecimal("100.00"))),
                List.of(new RevenueReportResponse.TopProductItem(
                        UUID.randomUUID(), UUID.randomUUID(), "SKU-1", "=MaliciousProduct", "Trắng 305mm",
                        "Trắng", "305mm", "Bồn cầu", "TOTO", BigDecimal.valueOf(3), 2,
                        new BigDecimal("3500000"), new BigDecimal("70.00"))));
    }

    private static InventoryValuationReportResponse sampleInventoryReport() {
        return new InventoryValuationReportResponse(
                OffsetDateTime.of(2026, 11, 30, 15, 30, 0, 0, ZoneOffset.ofHours(7)),
                new InventoryValuationReportResponse.Filters(
                        "WH_MAIN", null, null, null, InventoryCostBasis.CATALOG_COST,
                        90, true, null, "onHandCostValue", "DESC"),
                new InventoryValuationReportResponse.Summary(
                        65, 50, 10, 5,
                        BigDecimal.valueOf(100), BigDecimal.valueOf(10), BigDecimal.valueOf(90),
                        new BigDecimal("10000000"), new BigDecimal("1000000"), new BigDecimal("9000000"),
                        new BigDecimal("14000000"), new BigDecimal("4000000"), new BigDecimal("28.57"),
                        1, 0, BigDecimal.ZERO, 2, new BigDecimal("2000000")),
                List.of(new InventoryValuationReportResponse.WarehouseValuation(
                        "WH_MAIN", 65, BigDecimal.valueOf(100),
                        new BigDecimal("10000000"), new BigDecimal("14000000"), new BigDecimal("100.00"))),
                List.of(new InventoryValuationReportResponse.CategoryValuation(
                        UUID.randomUUID(), "502", "Bồn cầu", 65, BigDecimal.valueOf(100),
                        new BigDecimal("10000000"), new BigDecimal("14000000"), new BigDecimal("100.00"))),
                List.of(new InventoryValuationReportResponse.BrandValuation(
                        UUID.randomUUID(), "TOTO", "TOTO", 65, BigDecimal.valueOf(100),
                        new BigDecimal("10000000"), new BigDecimal("14000000"), new BigDecimal("100.00"))),
                new InventoryValuationReportResponse.ItemPage(
                        List.of(new InventoryValuationReportResponse.ValuationItem(
                                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                                "SKU-TOTO-01", "Bồn cầu 1 khối", "Trắng", "Trắng", "305mm", "Bộ",
                                "Bồn cầu", "TOTO", "WH_MAIN", "ACTIVE", "IN_STOCK",
                                BigDecimal.TEN, BigDecimal.ONE, BigDecimal.valueOf(9), BigDecimal.valueOf(2),
                                new BigDecimal("1000000"), new BigDecimal("1400000"),
                                new BigDecimal("10000000"), new BigDecimal("1000000"),
                                new BigDecimal("9000000"), new BigDecimal("14000000"),
                                new BigDecimal("4000000"), Instant.now(), 120, true)),
                        0, 50, 65, 2));
    }
}
