package com.aquasuite.ims.controller.dashboard;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;
import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse.*;
import com.aquasuite.ims.dto.finance.response.DebtDashboardStatsResponse;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
import com.aquasuite.ims.service.dashboard.DashboardService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {DashboardController.class},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {AuthSecurityConfig.class, AccessAuthenticationConverter.class}))
@Import({GlobalExceptionHandler.class, DashboardControllerSecurityTest.TestSecurityConfig.class})
class DashboardControllerSecurityTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private static final LocalDate TO = LocalDate.of(2026, 11, 29);

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DashboardService dashboardService;

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/overview"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void shopOwnerCanReadOverviewForGivenRange() throws Exception {
        when(dashboardService.overview(FROM, TO)).thenReturn(sample());

        mockMvc.perform(get("/api/v1/dashboard/overview").param("from", "2026-11-01").param("to", "2026-11-29"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.orders.count").value(3))
                .andExpect(jsonPath("$.data.cash.net").value(90))
                .andExpect(jsonPath("$.data.pendingWork.ordersPendingConfirmation").value(2));
        verify(dashboardService).overview(FROM, TO);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void invalidDateIsBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/overview").param("from", "29-11-2026"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(dashboardService);
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void accountantCannotReadOverview() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/overview")).andExpect(status().isForbidden());
        verifyNoInteractions(dashboardService);
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffCannotReadOverview() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/overview")).andExpect(status().isForbidden());
        verifyNoInteractions(dashboardService);
    }

    private static DashboardOverviewResponse sample() {
        return new DashboardOverviewResponse(
                new Period(FROM, TO, LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 31)),
                new OrderKpi(3, BigDecimal.valueOf(300), 1, BigDecimal.TEN),
                new CashKpi(BigDecimal.valueOf(100), BigDecimal.TEN, BigDecimal.valueOf(90),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                new AmountKpi(BigDecimal.valueOf(200), BigDecimal.ZERO),
                DebtDashboardStatsResponse.builder().totalOutstanding(BigDecimal.ONE)
                        .overdueCustomerCount(1).creditBlockedCustomerCount(0).build(),
                new InventoryKpi(4, 1),
                List.of(),
                new PendingWork(2, 0, 0, 0, 0, 0, 0, 0, 0),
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
