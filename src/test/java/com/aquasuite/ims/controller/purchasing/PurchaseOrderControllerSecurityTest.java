package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.purchasing.request.ReplenishmentCandidateFilterRequest;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierItemOptionResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
import com.aquasuite.ims.service.purchasing.PurchaseOrderService;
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
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử phân quyền @PreAuthorize và HTTP contract cho các endpoint khởi tạo PO từ Tồn kho:
 * /restock-prefill, /suppliers và /supplier-items (keyword).
 */
@WebMvcTest(
        controllers = PurchaseOrderController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {AuthSecurityConfig.class, AccessAuthenticationConverter.class}))
@Import({GlobalExceptionHandler.class, PurchaseOrderControllerSecurityTest.TestSecurityConfig.class})
class PurchaseOrderControllerSecurityTest {

    private static final UUID VARIANT_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID SUPPLIER_ID = UUID.fromString("30000000-0000-4000-8000-000000000010");

    @Autowired private MockMvc mockMvc;

    @MockBean private PurchaseOrderService purchaseOrderService;

    @Test
    void unauthenticatedRestockPrefillIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/purchase-orders/restock-prefill")
                        .param("variantIds", VARIANT_ID.toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void accountantCanGetRestockPrefill() throws Exception {
        PurchaseOrderRestockPrefillResponse payload = PurchaseOrderRestockPrefillResponse.builder()
                .preferredSupplierId(SUPPLIER_ID)
                .candidateSuppliers(List.of())
                .items(List.of(PurchaseOrderRestockPrefillResponse.PrefillItem.builder()
                        .variantId(VARIANT_ID)
                        .sku("SKU-INAX-01")
                        .productName("Vòi lavabo")
                        .unit("cái")
                        .active(true)
                        .suggestedQty(new BigDecimal("15"))
                        .build()))
                .build();
        when(purchaseOrderService.getRestockPrefill(anyList())).thenReturn(payload);

        mockMvc.perform(get("/api/v1/purchase-orders/restock-prefill")
                        .param("variantIds", VARIANT_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.preferredSupplierId").value(SUPPLIER_ID.toString()))
                .andExpect(jsonPath("$.data.items[0].sku").value("SKU-INAX-01"))
                .andExpect(jsonPath("$.data.items[0].suggestedQty").value(15));

        verify(purchaseOrderService).getRestockPrefill(List.of(VARIANT_ID));
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void shopOwnerCanGetRestockPrefillViaPurchasingAlias() throws Exception {
        when(purchaseOrderService.getRestockPrefill(anyList())).thenReturn(
                PurchaseOrderRestockPrefillResponse.builder()
                        .candidateSuppliers(List.of())
                        .items(List.of())
                        .build());

        mockMvc.perform(get("/api/v1/purchasing/purchase-orders/restock-prefill")
                        .param("variantIds", VARIANT_ID.toString()))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotGetRestockPrefill() throws Exception {
        mockMvc.perform(get("/api/v1/purchase-orders/restock-prefill")
                        .param("variantIds", VARIANT_ID.toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void accountantCanGetActiveSuppliers() throws Exception {
        when(purchaseOrderService.getActiveSuppliers()).thenReturn(List.of(
                SupplierOptionResponse.builder()
                        .supplierId(SUPPLIER_ID)
                        .supplierCode("SUP-001")
                        .supplierName("Inax LIXIL Vietnam")
                        .build()));

        mockMvc.perform(get("/api/v1/purchase-orders/suppliers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].supplierCode").value("SUP-001"));
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffCanGetActiveSuppliers() throws Exception {
        when(purchaseOrderService.getActiveSuppliers()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/purchase-orders/suppliers"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotGetActiveSuppliers() throws Exception {
        mockMvc.perform(get("/api/v1/purchase-orders/suppliers"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void supplierItemsForwardsOptionalKeyword() throws Exception {
        when(purchaseOrderService.getSupplierItems(SUPPLIER_ID, true, "inax"))
                .thenReturn(List.of(SupplierItemOptionResponse.builder()
                        .variantId(VARIANT_ID)
                        .sku("SKU-INAX-01")
                        .build()));

        mockMvc.perform(get("/api/v1/purchase-orders/supplier-items")
                        .param("supplierId", SUPPLIER_ID.toString())
                        .param("all", "true")
                        .param("keyword", "inax"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].sku").value("SKU-INAX-01"));

        verify(purchaseOrderService).getSupplierItems(SUPPLIER_ID, true, "inax");
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void salesStaffCanGetReplenishmentCandidates() throws Exception {
        when(purchaseOrderService.getReplenishmentCandidates(any(ReplenishmentCandidateFilterRequest.class)))
                .thenReturn(PageResponse.of(List.of(
                        ReplenishmentCandidateResponse.builder()
                                .variantId(VARIANT_ID)
                                .sku("SKU-INAX-01")
                                .productName("Bồn cầu")
                                .unit("cái")
                                .availableQty(BigDecimal.ZERO)
                                .minimumQty(new BigDecimal("5"))
                                .incomingQty(BigDecimal.ZERO)
                                .suggestedQty(new BigDecimal("5"))
                                .build()), 0, 25, 1, 1));

        mockMvc.perform(get("/api/v1/purchasing/purchase-orders/replenishment-candidates")
                        .param("stockCondition", StockConditionFilter.LOW_STOCK.name()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].sku").value("SKU-INAX-01"));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotGetReplenishmentCandidates() throws Exception {
        mockMvc.perform(get("/api/v1/purchasing/purchase-orders/replenishment-candidates"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedReplenishmentCategoriesIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/purchasing/purchase-orders/replenishment-categories"))
                .andExpect(status().isUnauthorized());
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
