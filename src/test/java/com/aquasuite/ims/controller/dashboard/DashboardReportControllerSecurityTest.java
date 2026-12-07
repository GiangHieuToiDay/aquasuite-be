package com.aquasuite.ims.controller.dashboard;

import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Filters;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Period;
import com.aquasuite.ims.dto.dashboard.response.RevenueReportResponse.Summary;
import com.aquasuite.ims.enums.dashboard.ReportGranularity;
import com.aquasuite.ims.enums.dashboard.ReportRevenueBasis;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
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
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(revenueReportService);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void shopOwnerCanReadRevenueReport() throws Exception {
        when(revenueReportService.getRevenueReport(
                FROM, TO, ReportGranularity.WEEK, ReportRevenueBasis.ORDER, "COUNTER", "RETAIL", 15))
                .thenReturn(sample());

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
                .thenReturn(sample());

        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(revenueReportService).getRevenueReport(null, null, null, null, null, null, null);
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffCannotReadRevenueReport() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(revenueReportService);
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotReadRevenueReport() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(revenueReportService);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void invalidGranularityIsBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/reports/revenue").param("granularity", "YEARLY"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(revenueReportService);
    }

    private static RevenueReportResponse sample() {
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
