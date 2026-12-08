package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationResponse;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import com.aquasuite.ims.service.purchasing.SupplierQuotationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(SupplierQuotationControllerSecurityTest.Config.class)
class SupplierQuotationControllerSecurityTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class Config {
        @Bean
        SupplierQuotationService supplierQuotationService() {
            return mock(SupplierQuotationService.class);
        }

        @Bean
        SupplierQuotationController supplierQuotationController(SupplierQuotationService service) {
            return new SupplierQuotationController(service);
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
    @Autowired private SupplierQuotationService quotationService;

    @BeforeEach
    void resetMock() {
        reset(quotationService);
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    @DisplayName("PR 4: SALES_STAFF bị chặn 403 trên mọi endpoint Báo giá NCC")
    void salesStaffForbiddenOnSupplierQuotations() throws Exception {
        UUID id = UUID.randomUUID();
        UUID attId = UUID.randomUUID();
        mvc().perform(get("/api/v1/purchasing/supplier-quotations")).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/supplier-quotations/{id}", id)).andExpect(status().isForbidden());
        mvc().perform(post("/api/v1/purchasing/supplier-quotations/{id}/accept", id)).andExpect(status().isForbidden());
        mvc().perform(get("/api/v1/purchasing/supplier-quotations/{id}/attachments/{attId}/download", id, attId))
                .andExpect(status().isForbidden());
        verifyNoInteractions(quotationService);
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    @DisplayName("PR 4: ACCOUNTANT duyệt ACCEPT và tải file với header Content-Disposition attachment + nosniff")
    void accountantCanAcceptAndDownloadWithSafeHeaders() throws Exception {
        UUID id = UUID.randomUUID();
        UUID attId = UUID.randomUUID();
        when(quotationService.acceptQuotation(any(), any()))
                .thenReturn(SupplierQuotationResponse.builder().supplierQuotationId(id).status(SupplierQuotationStatus.ACCEPTED).build());
        when(quotationService.downloadAttachment(id, attId))
                .thenReturn(new StorageUploadPolicy.StoredObject(
                        "%PDF-1.7\nok".getBytes(StandardCharsets.US_ASCII),
                        "application/pdf",
                        "baogia.pdf"));

        mvc().perform(post("/api/v1/purchasing/supplier-quotations/{id}/accept", id))
                .andExpect(status().isOk());

        mvc().perform(get("/api/v1/purchasing/supplier-quotations/{id}/attachments/{attId}/download", id, attId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")));
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    @DisplayName("GET /supplier-quotations?page=0&size=20 serialize PageResponse<SupplierQuotationListItemResponse> 200 OK")
    void listReturns200WithPageResponse() throws Exception {
        UUID id = UUID.randomUUID();
        UUID supplierId = UUID.randomUUID();
        PageResponse<SupplierQuotationListItemResponse> page = PageResponse.<SupplierQuotationListItemResponse>builder()
                .items(List.of(SupplierQuotationListItemResponse.builder()
                        .supplierQuotationId(id)
                        .quotationCode("SQ-202612-0001")
                        .supplierId(supplierId)
                        .supplierName("Inax VN")
                        .status(SupplierQuotationStatus.DRAFT)
                        .quotationDate(LocalDate.now())
                        .itemCount(1)
                        .attachmentCount(1)
                        .createdAt(OffsetDateTime.now())
                        .updatedAt(OffsetDateTime.now())
                        .build()))
                .page(0)
                .size(20)
                .totalElements(1)
                .totalPages(1)
                .build();
        when(quotationService.listQuotations(any())).thenReturn(page);

        mvc().perform(get("/api/v1/purchasing/supplier-quotations?page=0&size=20"))
                .andExpect(status().isOk());
    }
}
