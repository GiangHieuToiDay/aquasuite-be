package com.aquasuite.ims.controller.crm;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.crm.response.CustomerDashboardResponse;
import com.aquasuite.ims.dto.crm.response.CustomerResponse;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.enums.crm.CustomerType;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.integration.crm.CreditEvidenceStorageService;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
import com.aquasuite.ims.service.crm.CustomerCreditProfileService;
import com.aquasuite.ims.service.crm.CustomerDashboardService;
import com.aquasuite.ims.service.iam.IamQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = CustomerController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {AuthSecurityConfig.class, AccessAuthenticationConverter.class}))
@Import({GlobalExceptionHandler.class, CustomerControllerSecurityTest.TestSecurityConfig.class})
class CustomerControllerSecurityTest {

    private static final UUID CUSTOMER_ID = UUID.fromString("50000000-0000-4000-8000-000000000001");

    @Autowired private MockMvc mockMvc;

    @MockBean private CustomerRepository customerRepository;
    @MockBean private CustomerCreditProfileService customerCreditProfileService;
    @MockBean private CustomerDashboardService customerDashboardService;
    @MockBean private CreditEvidenceStorageService creditEvidenceStorageService;
    @MockBean private IamQueryService iamApi;

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffGetsDashboardWithoutFullDebtAndCanUpdateCustomer() throws Exception {
        CustomerDashboardResponse dash = CustomerDashboardResponse.builder()
                .profile(CustomerResponse.builder().customerId(CUSTOMER_ID).customerCode("CUS-01").customerName("Khach A").build())
                .kpi(CustomerDashboardResponse.KpiSummary.builder().totalOrders(1).build())
                .orders(List.of()).quotations(List.of()).warrantyCards(List.of()).warrantyTickets(List.of())
                .projects(List.of()).deliveryAddresses(List.of())
                .build();
        when(customerDashboardService.getDashboard(CUSTOMER_ID, false)).thenReturn(dash);

        mockMvc.perform(get("/api/v1/crm/customers/{id}/dashboard", CUSTOMER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profile.customerCode").value("CUS-01"));
        verify(customerDashboardService).getDashboard(CUSTOMER_ID, false);

        Customer existing = Customer.builder()
                .customerId(CUSTOMER_ID).customerCode("CUS-01").customerName("Old").phone("0912345678")
                .customerType(CustomerType.RETAIL).creditLimit(BigDecimal.ZERO).status("ACTIVE").build();
        when(customerRepository.findById(CUSTOMER_ID)).thenReturn(Optional.of(existing));
        when(customerRepository.existsByPhoneAndCustomerIdNot("0912345678", CUSTOMER_ID)).thenReturn(false);
        when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put("/api/v1/crm/customers/{id}", CUSTOMER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerName\":\"Khach Moi\",\"phone\":\"0912345678\",\"customerType\":\"CONTRACTOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.customerName").value("Khach Moi"));
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void accountantGetsDashboardWithFullDebtButCannotEditCustomer() throws Exception {
        CustomerDashboardResponse dash = CustomerDashboardResponse.builder()
                .profile(CustomerResponse.builder().customerId(CUSTOMER_ID).customerCode("CUS-01").customerName("Khach A").build())
                .kpi(CustomerDashboardResponse.KpiSummary.builder().build())
                .orders(List.of()).quotations(List.of()).warrantyCards(List.of()).warrantyTickets(List.of())
                .projects(List.of()).deliveryAddresses(List.of())
                .build();
        when(customerDashboardService.getDashboard(CUSTOMER_ID, true)).thenReturn(dash);
        when(customerRepository.searchCustomers(any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/crm/customers"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/crm/customers/{id}/dashboard", CUSTOMER_ID))
                .andExpect(status().isOk());
        verify(customerDashboardService).getDashboard(CUSTOMER_ID, true);

        mockMvc.perform(put("/api/v1/crm/customers/{id}", CUSTOMER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerName\":\"Khach Moi\",\"phone\":\"0912345678\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerRoleCannotAccessInternalDashboard() throws Exception {
        mockMvc.perform(get("/api/v1/crm/customers/{id}/dashboard", CUSTOMER_ID))
                .andExpect(status().isForbidden());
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
