package com.aquasuite.ims.controller.finance;

import com.aquasuite.ims.common.ApiResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingReportResponse;
import com.aquasuite.ims.dto.finance.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.finance.response.PnlDrilldownItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.RevenueReportResponse;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.service.finance.FinancialReportExportService;
import com.aquasuite.ims.service.finance.FinancialReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/finance/reports")
@PreAuthorize("hasAnyRole('ACCOUNTANT', 'SHOP_OWNER')")
@RequiredArgsConstructor
public class FinancialReportController {

    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final FinancialReportService reportService;
    private final FinancialReportExportService exportService;

    @GetMapping("/revenue")
    public ApiResponse<RevenueReportResponse> getRevenueReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "DAY") String groupBy) {
        return ApiResponse.ok(reportService.getRevenueReport(from, to, groupBy));
    }

    @GetMapping("/pnl")
    public ApiResponse<PnlReportResponse> getPnlReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(reportService.getPnlReport(from, to));
    }

    @GetMapping("/pnl/drilldown")
    public ApiResponse<List<PnlDrilldownItemResponse>> getPnlDrilldown(
            @RequestParam String lineCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(reportService.getPnlDrilldown(lineCode, from, to));
    }

    @GetMapping("/debt-aging")
    public ApiResponse<DebtAgingReportResponse> getDebtAgingReport(
            @RequestParam(defaultValue = "AR") String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        return ApiResponse.ok(reportService.getDebtAgingReport(type, asOfDate));
    }

    @GetMapping("/inventory-valuation")
    public ApiResponse<InventoryValuationReportResponse> getInventoryValuationReport(
            @RequestParam(required = false) String warehouseCode,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(reportService.getInventoryValuationReport(warehouseCode, categoryId, brandId, keyword));
    }

    @GetMapping("/export/excel")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "DAY") String groupBy,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
            @RequestParam(required = false) String warehouseCode,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) String keyword) {
        StatementDocument doc = exportService.exportExcel(
                type, from, to, groupBy, asOfDate, warehouseCode, categoryId, brandId, keyword);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(XLSX_MEDIA_TYPE)
                .body(doc.bytes());
    }

    @GetMapping("/export/pdf")
    public ResponseEntity<byte[]> exportPdf(
            @RequestParam String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "DAY") String groupBy,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
            @RequestParam(required = false) String warehouseCode,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) String keyword) {
        StatementDocument doc = exportService.exportPdf(
                type, from, to, groupBy, asOfDate, warehouseCode, categoryId, brandId, keyword);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_PDF)
                .body(doc.bytes());
    }
}
