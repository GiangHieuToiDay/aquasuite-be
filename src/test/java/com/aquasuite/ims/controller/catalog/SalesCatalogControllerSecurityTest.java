package com.aquasuite.ims.controller.catalog;

import com.aquasuite.ims.dto.catalog.response.SalesCatalogDetailResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogItemResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogPageResponse;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
import com.aquasuite.ims.service.catalog.SalesCatalogQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = SalesCatalogController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {AuthSecurityConfig.class, AccessAuthenticationConverter.class}))
@Import({GlobalExceptionHandler.class, SalesCatalogControllerSecurityTest.TestSecurityConfig.class})
class SalesCatalogControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SalesCatalogQueryService salesCatalogQueryService;

    @Test
    void publicGuestCanFetchPagedCatalog() throws Exception {
        UUID vId = UUID.randomUUID();
        when(salesCatalogQueryService.getPagedCatalog(
                eq("PRODUCT"), any(), any(), any(), eq("ALL"), eq(false), eq("RECOMMENDED"), eq(0), eq(12)))
                .thenReturn(SalesCatalogPageResponse.builder()
                        .items(List.of(SalesCatalogItemResponse.builder()
                                .variantId(vId)
                                .sku("SKU-01")
                                .name("Lavabo TOTO")
                                .brand("TOTO")
                                .category("Chậu rửa")
                                .unit("Cái")
                                .sellingPrice(new BigDecimal("2500000"))
                                .availableStock(BigDecimal.TEN)
                                .isCombo(false)
                                .build()))
                        .page(0)
                        .size(12)
                        .totalElements(1)
                        .totalPages(1)
                        .totalRegularCount(1)
                        .totalComboCount(0)
                        .categories(List.of())
                        .brands(List.of("TOTO"))
                        .featuredItems(List.of())
                        .build());

        mockMvc.perform(get("/api/v1/sales/catalog-items/paged")
                        .param("tab", "PRODUCT")
                        .param("page", "0")
                        .param("size", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].sku").value("SKU-01"));
    }

    @Test
    void publicGuestCanFetchCatalogDetail() throws Exception {
        UUID vId = UUID.randomUUID();
        when(salesCatalogQueryService.getCatalogItemDetail("SKU-01"))
                .thenReturn(SalesCatalogDetailResponse.builder()
                        .item(SalesCatalogItemResponse.builder()
                                .variantId(vId)
                                .sku("SKU-01")
                                .name("Lavabo TOTO")
                                .brand("TOTO")
                                .category("Chậu rửa")
                                .unit("Cái")
                                .sellingPrice(new BigDecimal("2500000"))
                                .availableStock(BigDecimal.TEN)
                                .isCombo(false)
                                .build())
                        .componentItems(List.of())
                        .relatedItems(List.of())
                        .build());

        mockMvc.perform(get("/api/v1/sales/catalog-items/detail/SKU-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.item.sku").value("SKU-01"));
    }

    @Test
    void unknownRouteReturns404InsteadOf500() throws Exception {
        mockMvc.perform(get("/api/v1/sales/catalog-items/unknown-route/extra"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYS_004"));
    }

    @TestConfiguration
    static class TestSecurityConfig {
        @Bean
        SecurityFilterChain testFilterChain(HttpSecurity http) throws Exception {
            return http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth
                            .requestMatchers(HttpMethod.GET,
                                    "/api/v1/sales/catalog-items/**",
                                    "/api/v1/catalog/sales-items/**")
                            .permitAll()
                            .anyRequest().authenticated())
                    .build();
        }
    }
}
