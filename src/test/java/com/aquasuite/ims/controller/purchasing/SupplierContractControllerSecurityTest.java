package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.dto.purchasing.response.SupplierContractResponse;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import com.aquasuite.ims.service.purchasing.SupplierContractService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(SupplierContractControllerSecurityTest.Config.class)
class SupplierContractControllerSecurityTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class Config {
        @Bean
        SupplierContractService supplierContractService() {
            return mock(SupplierContractService.class);
        }

        @Bean
        SupplierContractController supplierContractController(SupplierContractService service) {
            return new SupplierContractController(service);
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
    }

    @Autowired private WebApplicationContext context;
    @Autowired private SupplierContractService contractService;

    @BeforeEach
    void resetMock() {
        reset(contractService);
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    @DisplayName("PR 6: SALES_STAFF bị chặn 403 trên mọi endpoint Hợp đồng NCC")
    void salesStaffForbiddenOnContracts() throws Exception {
        UUID id = UUID.randomUUID();
        UUID attId = UUID.randomUUID();
        mvc().perform(get("/api/v1/purchasing/supplier-contracts")).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/supplier-contracts/alerts")).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/supplier-contracts/{id}", id)).andExpect(status().isForbidden());
        mvc().perform(post("/api/v1/purchasing/supplier-contracts/{id}/activate", id)).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/supplier-contracts/{id}/attachments/{attId}/download", id, attId))
                .andExpect(status().isForbidden());
        verifyNoInteractions(contractService);
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    @DisplayName("PR 6: ACCOUNTANT xem/tạo/tải file được (kèm attachment + nosniff) nhưng bị 403 ở activate/terminate/amendments")
    void accountantAllowedReadWriteButForbiddenOnOwnerLifecycleActions() throws Exception {
        UUID id = UUID.randomUUID();
        UUID attId = UUID.randomUUID();
        when(contractService.downloadAttachment(id, attId)).thenReturn(
                new StorageUploadPolicy.StoredObject(
                        "%PDF-1.4".getBytes(StandardCharsets.UTF_8),
                        "application/pdf",
                        "hop-dong.pdf"));

        mvc().perform(get("/api/v1/purchasing/supplier-contracts/{id}/attachments/{attId}/download", id, attId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")));

        mvc().perform(post("/api/v1/purchasing/supplier-contracts/{id}/activate", id))
                .andExpect(status().isForbidden());
        mvc().perform(post("/api/v1/purchasing/supplier-contracts/{id}/terminate", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Ngừng\"}"))
                .andExpect(status().isForbidden());
        mvc().perform(post("/api/v1/purchasing/supplier-contracts/{id}/amendments", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"fieldName\":\"EFFECTIVE_TO\",\"newEffectiveTo\":\"2027-12-31\",\"reason\":\"Gia hạn\"}"))
                .andExpect(status().isForbidden());

        // ACCOUNTANT được phép xóa/lưu trữ bản nháp
        mvc().perform(delete("/api/v1/purchasing/supplier-contracts/{id}", id))
                .andExpect(status().isOk());
        verify(contractService).deleteDraft(id);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    @DisplayName("PR 6: SHOP_OWNER được kích hoạt hợp đồng")
    void shopOwnerCanActivateContract() throws Exception {
        UUID id = UUID.randomUUID();
        when(contractService.activate(eq(id), any())).thenReturn(SupplierContractResponse.builder()
                .supplierContractId(id)
                .contractCode("HD-202612-0001")
                .status(SupplierContractStatus.ACTIVE)
                .build());

        mvc().perform(post("/api/v1/purchasing/supplier-contracts/{id}/activate", id))
                .andExpect(status().isOk());
        verify(contractService).activate(eq(id), any());
    }
}
