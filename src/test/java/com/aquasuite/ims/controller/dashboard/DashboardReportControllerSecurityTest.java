package com.aquasuite.ims.controller.dashboard;

import com.aquasuite.ims.dto.dashboard.response.ExportedReportFile;
import com.aquasuite.ims.dto.dashboard.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Filters;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Period;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Summary;
import com.aquasuite.ims.enums.dashboard.InventoryCostBasis;
import com.aquasuite.ims.enums.dashboard.ReportExportFormat;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
import com.aquasuite.ims.service.dashboard.InventoryValuationReportService;
import com.aquasuite.ims.service.dashboard.RevenueReportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {DashboardReportController.class},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {AuthSecurityConfig.class, AccessAuthenticationConverter.class}))
@Import({GlobalExceptionHandler.class, DashboardReportControllerSecurityTest.TestSecurityConfig.class})
class DashboardReportControllerSecurityTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private static final LocalDate TO = LocalDate.of(2026, 11, 30);

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RevenueReportService revenueReportService;

    @MockBean
    private InventoryValuationReportService inventoryValuationReportService;

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(revenueReportService, inventoryValuationReportService);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void shopOwnerCanReadRevenueReport() throws Exception {
        when(revenueReportService.getRevenueReport(
                FROM, TO, ReportGranularity.WEEK, ReportRevenueBasis.ORDER, "COUNTER", "RETAIL", 15))
                .thenReturn(sampleRevenue());

        mockMvc.perform(get("/api/v1/dashboard/reports/revenue")
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-30")
                        .param("granularity", "WEEK")
                        .param("basis", "ORDER")
                        .param("channel", "COUNTER")
                        .param("orderType", "RETAIL")
                        .param("topLimit", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.period.granularity").value("WEEK"))
                .andExpect(jsonPath("$.data.summary.primaryRevenue").value(5000000));

        verify(revenueReportService).getRevenueReport(
                FROM, TO, ReportGranularity.WEEK, ReportRevenueBasis.ORDER, "COUNTER", "RETAIL", 15);
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void accountantCanReadRevenueReport() throws Exception {
        when(revenueReportService.getRevenueReport(null, null, null, null, null, null, null))
                .thenReturn(sampleRevenue());

        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(revenueReportService).getRevenueReport(null, null, null, null, null, null, null);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void shopOwnerCanReadInventoryValuationReport() throws Exception {
        when(inventoryValuationReportService.getInventoryValuationReport(
                "WH_MAIN", null, null, InventoryStockStatus.LOW_STOCK,
                InventoryCostBasis.WEIGHTED_RECEIPT_COST, 60, true, "TOTO",
                "onHandCostValue", "desc", 0, 20))
                .thenReturn(sampleInventoryValuation());

        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation")
                        .param("warehouseCode", "WH_MAIN")
                        .param("stockStatus", "LOW_STOCK")
                        .param("costBasis", "WEIGHTED_RECEIPT_COST")
                        .param("slowMovingDays", "60")
                        .param("onlyInStock", "true")
                        .param("keyword", "TOTO")
                        .param("sortBy", "onHandCostValue")
                        .param("direction", "desc")
                        .param("page", "0")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.summary.totalOnHandCostValue").value(12000000));

        verify(inventoryValuationReportService).getInventoryValuationReport(
                "WH_MAIN", null, null, InventoryStockStatus.LOW_STOCK,
                InventoryCostBasis.WEIGHTED_RECEIPT_COST, 60, true, "TOTO",
                "onHandCostValue", "desc", 0, 20);
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void accountantCanReadInventoryValuationReport() throws Exception {
        when(inventoryValuationReportService.getInventoryValuationReport(
                null, null, null, null, null, null, null, null, null, null, null, null))
                .thenReturn(sampleInventoryValuation());

        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(inventoryValuationReportService).getInventoryValuationReport(
                null, null, null, null, null, null, null, null, null, null, null, null);
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffCannotReadReports() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(revenueReportService, inventoryValuationReportService);
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotReadReports() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(revenueReportService, inventoryValuationReportService);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void shopOwnerAndAccountantCanExportRevenueAndInventoryReports() throws Exception {
        ExportedReportFile xlsx = new ExportedReportFile(
                "bao-cao-doanh-thu-20261101-20261130.xlsx",
                ReportExportFormat.XLSX.contentType(),
                new byte[]{1, 2, 3});
        when(revenueReportService.exportRevenueReport(
                FROM, TO, null, null, null, null, null, ReportExportFormat.XLSX))
                .thenReturn(xlsx);

        mockMvc.perform(get("/api/v1/dashboard/reports/revenue/export")
                        .param("format", "xlsx")
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-30"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"bao-cao-doanh-thu-20261101-20261130.xlsx\""))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType(ReportExportFormat.XLSX.contentType()));

        ExportedReportFile pdf = new ExportedReportFile(
                "bao-cao-dinh-gia-ton-kho-20261130.pdf",
                ReportExportFormat.PDF.contentType(),
                new byte[]{37, 80, 68, 70, 45});
        when(inventoryValuationReportService.exportInventoryValuationReport(
                null, null, null, null, null, null, null, null, null, null, ReportExportFormat.PDF))
                .thenReturn(pdf);

        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation/export")
                        .param("format", "pdf"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"bao-cao-dinh-gia-ton-kho-20261130.pdf\""))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType(ReportExportFormat.PDF.contentType()));
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffCannotExportReports() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue/export")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation/export")).andExpect(status().isForbidden());
        verifyNoInteractions(revenueReportService, inventoryValuationReportService);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void invalidEnumParamsAreBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue").param("granularity", "YEARLY"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/dashboard/reports/inventory-valuation").param("costBasis", "FIFO"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue/export").param("format", "csv"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(revenueReportService, inventoryValuationReportService);
    }

    private static RevenueReportResponse sampleRevenue() {
        return new RevenueReportResponse(
                new Period(FROM, TO, LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 31),
                        ReportGranularity.WEEK, ReportRevenueBasis.ORDER),
                new Filters("COUNTER", "RETAIL", 15),
                new Summary(
                        5, 4, new BigDecimal("25.00"),
                        new BigDecimal("5000000"), new BigDecimal("4000000"), new BigDecimal("25.00"),
                        new BigDecimal("1000000.00"), new BigDecimal("1000000.00"),
                        5, new BigDecimal("5200000"), new BigDecimal("200000"), new BigDecimal("5000000"),
                        3, new BigDecimal("3000000"), new BigDecimal("300000"), new BigDecimal("3300000"),
                        new BigDecimal("4500000"), new BigDecimal("100000"), new BigDecimal("4400000"),
                        new BigDecimal("3800000")),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    private static InventoryValuationReportResponse sampleInventoryValuation() {
        return new InventoryValuationReportResponse(
                OffsetDateTime.of(2026, 11, 30, 10, 0, 0, 0, ZoneOffset.ofHours(7)),
                new InventoryValuationReportResponse.Filters(
                        "WH_MAIN", null, null, InventoryStockStatus.LOW_STOCK,
                        InventoryCostBasis.WEIGHTED_RECEIPT_COST, 60, true, "TOTO",
                        "onHandCostValue", "DESC"),
                new InventoryValuationReportResponse.Summary(
                        10, 6, 3, 1,
                        BigDecimal.valueOf(50), BigDecimal.valueOf(5), BigDecimal.valueOf(45),
                        new BigDecimal("12000000"), new BigDecimal("1000000"), new BigDecimal("11000000"),
                        new BigDecimal("16000000"), new BigDecimal("4000000"), new BigDecimal("25.00"),
                        1, 0, BigDecimal.ZERO, 2, new BigDecimal("2000000")),
                List.of(),
                List.of(),
                List.of(),
                new InventoryValuationReportResponse.ItemPage(List.of(), 0, 20, 0, 0));
    }

    @TestConfiguration
    @EnableMethodSecurity
    static class TestSecurityConfig {
        @Bean
        SecurityFilterChain testSecurityFilterChain(HttpSecurity http) throws Exception {
            return http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
                    .httpBasic(httpBasic -> { })
                    .build();
        }
    }
}
