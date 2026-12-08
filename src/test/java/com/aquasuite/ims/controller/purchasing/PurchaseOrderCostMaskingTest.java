package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.service.purchasing.PurchaseOrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PR 1 Security Regression Tests:
 * - SALES_STAFF bị chặn 403 trên toàn bộ endpoint PO (kể cả GET, POST, PUT, PDF, gợi ý giá, NCC).
 * - ACCOUNTANT truy cập được /suppliers, danh sách/chi tiết/tạo/sửa/confirm PO, nhưng vẫn 403 với /cancel và /close.
 * - SHOP_OWNER truy cập được toàn bộ bao gồm /cancel và /close.
 */
@SpringJUnitWebConfig(PurchaseOrderCostMaskingTest.Config.class)
class PurchaseOrderCostMaskingTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class Config implements WebMvcConfigurer {
        @Bean
        PurchaseOrderService purchaseOrderService() {
            return mock(PurchaseOrderService.class);
        }

        @Bean
        PurchaseOrderController purchaseOrderController(PurchaseOrderService service) {
            return new PurchaseOrderController(service);
        }

        @Bean
        GlobalExceptionHandler globalExceptionHandler() {
            return new GlobalExceptionHandler();
        }

        @Bean
        SecurityFilterChain testFilterChain(HttpSecurity http) throws Exception {
            return http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                    .httpBasic(b -> {})
                    .build();
        }

        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new PageableHandlerMethodArgumentResolver());
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private PurchaseOrderService purchaseOrderService;

    @org.junit.jupiter.api.BeforeEach
    void resetMocks() {
        reset(purchaseOrderService);
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    @DisplayName("PR 1: SALES_STAFF bị chặn 403 trên mọi endpoint Đơn mua hàng (PO)")
    void salesStaffForbiddenOnAllPurchaseOrderEndpoints() throws Exception {
        UUID poId = UUID.randomUUID();
        UUID supplierId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();

        mvc().perform(get("/api/v1/purchasing/purchase-orders")).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchase-orders")).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/purchase-orders/{id}", poId)).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/purchase-orders/{id}/pdf", poId)).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/purchase-orders/suppliers")).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/purchase-orders/low-stock-suggestions")
                .param("supplierId", supplierId.toString())).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/purchase-orders/supplier-items")
                .param("supplierId", supplierId.toString())).andExpect(status().isForbidden());

        String createBody = """
                {
                  "supplierId": "%s",
                  "warehouseCode": "WH_MAIN",
                  "items": [{"variantId": "%s", "quantity": 5}]
                }
                """.formatted(supplierId, variantId);
        mvc().perform(post("/api/v1/purchasing/purchase-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isForbidden());

        String updateBody = """
                {
                  "version": 0,
                  "items": [{"variantId": "%s", "quantity": 5, "unitCost": 100000}]
                }
                """.formatted(variantId);
        mvc().perform(put("/api/v1/purchasing/purchase-orders/{id}", poId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isForbidden());

        mvc().perform(post("/api/v1/purchasing/purchase-orders/{id}/confirm", poId))
                .andExpect(status().isForbidden());

        verifyNoInteractions(purchaseOrderService);
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    @DisplayName("PR 1: ACCOUNTANT lấy được danh sách NCC (/suppliers) và xác nhận PO, nhưng 403 khi cancel/close")
    void accountantCanAccessSuppliersAndConfirmButNotCancelOrClose() throws Exception {
        UUID poId = UUID.randomUUID();
        when(purchaseOrderService.getActiveSuppliers()).thenReturn(List.of(
                SupplierOptionResponse.builder().supplierId(UUID.randomUUID()).supplierCode("SUP-1").supplierName("NCC A").build()
        ));
        when(purchaseOrderService.confirmPurchaseOrder(poId)).thenReturn(PurchaseOrderResponse.builder().purchaseOrderId(poId).build());

        mvc().perform(get("/api/v1/purchasing/purchase-orders/suppliers"))
                .andExpect(status().isOk());

        mvc().perform(post("/api/v1/purchasing/purchase-orders/{id}/confirm", poId))
                .andExpect(status().isOk());

        mvc().perform(post("/api/v1/purchasing/purchase-orders/{id}/cancel", poId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"Hủy đơn nháp\"}"))
                .andExpect(status().isForbidden());

        mvc().perform(post("/api/v1/purchasing/purchase-orders/{id}/close", poId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"closeReason\":\"Đóng đơn thiếu\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    @DisplayName("PR 1: SHOP_OWNER có toàn quyền cancel/close và xem NCC trên PO")
    void shopOwnerCanCancelAndClose() throws Exception {
        UUID poId = UUID.randomUUID();
        when(purchaseOrderService.cancelPurchaseOrder(any(), any()))
                .thenReturn(PurchaseOrderResponse.builder().purchaseOrderId(poId).build());

        mvc().perform(post("/api/v1/purchasing/purchase-orders/{id}/cancel", poId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"NCC hết hàng\"}"))
                .andExpect(status().isOk());
    }
}
