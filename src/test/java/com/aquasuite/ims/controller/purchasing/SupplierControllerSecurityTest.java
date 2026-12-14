package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierDetailResponse;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
import com.aquasuite.ims.service.purchasing.SupplierService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = SupplierController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {AuthSecurityConfig.class, AccessAuthenticationConverter.class}))
@Import({GlobalExceptionHandler.class, SupplierControllerSecurityTest.TestSecurityConfig.class})
class SupplierControllerSecurityTest {

    private static final UUID SUPPLIER_ID = UUID.fromString("40000000-0000-4000-8000-000000000001");

    @Autowired private MockMvc mockMvc;

    @MockBean private SupplierService supplierService;

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffCanReadSuppliersButCannotCreate() throws Exception {
        when(supplierService.listSuppliers(any(), any(), any()))
                .thenReturn(PageResponse.of(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/purchasing/suppliers"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/purchasing/suppliers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierCode\":\"SUP-01\",\"supplierName\":\"Supplier 1\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void accountantCanCreateSupplierAndChangeStatus() throws Exception {
        SupplierDetailResponse detail = SupplierDetailResponse.builder()
                .supplierId(SUPPLIER_ID)
                .supplierCode("SUP-01")
                .supplierName("Supplier 1")
                .status(SupplierStatus.ACTIVE)
                .products(List.of())
                .build();
        when(supplierService.createSupplier(any())).thenReturn(detail);
        when(supplierService.updateSupplierStatus(any(), any())).thenReturn(detail);

        mockMvc.perform(post("/api/v1/purchasing/suppliers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierCode\":\"SUP-01\",\"supplierName\":\"Supplier 1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.supplierCode").value("SUP-01"));

        mockMvc.perform(patch("/api/v1/purchasing/suppliers/{id}/status", SUPPLIER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\",\"confirmCancelDraftPos\":false}"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotAccessSuppliers() throws Exception {
        mockMvc.perform(get("/api/v1/purchasing/suppliers"))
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
