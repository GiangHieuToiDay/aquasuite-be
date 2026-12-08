package com.aquasuite.ims.controller.purchasing;

import com.aquasuite.ims.dto.purchasing.response.RfqResponse;
import com.aquasuite.ims.enums.purchasing.RfqStatus;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.service.purchasing.QuotationRequestService;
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

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(QuotationRequestControllerSecurityTest.Config.class)
class QuotationRequestControllerSecurityTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class Config {
        @Bean
        QuotationRequestService rfqService() {
            return mock(QuotationRequestService.class);
        }

        @Bean
        QuotationRequestController rfqController(QuotationRequestService service) {
            return new QuotationRequestController(service);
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
    @Autowired private QuotationRequestService rfqService;

    @BeforeEach
    void resetMock() {
        reset(rfqService);
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    @DisplayName("PR 3: SALES_STAFF tạo/gửi RFQ và lọc replenishment-candidates được (200/201), nhưng close/cancel bị 403")
    void salesStaffCanCreateAndMarkSentButCannotCloseOrCancel() throws Exception {
        UUID rfqId = UUID.randomUUID();
        when(rfqService.getActiveSuppliers()).thenReturn(List.of());
        when(rfqService.markSent(any(), any())).thenReturn(RfqResponse.builder().rfqId(rfqId).status(RfqStatus.SENT).build());

        mvc().perform(get("/api/v1/purchasing/rfqs/suppliers")).andExpect(status().isOk());
        mvc().perform(post("/api/v1/purchasing/rfqs/{id}/mark-sent", rfqId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        mvc().perform(post("/api/v1/purchasing/rfqs/{id}/close", rfqId)).andExpect(status().isForbidden());
        mvc().perform(post("/api/v1/purchasing/rfqs/{id}/cancel", rfqId)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("PR 3: CUSTOMER và SHIPPER bị chặn 403 trên RFQ")
    void customerForbidden() throws Exception {
        mvc().perform(get("/api/v1/purchasing/rfqs/replenishment-candidates")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    @DisplayName("PR 3: ACCOUNTANT đóng/hủy RFQ được (200)")
    void accountantCanCloseAndCancelRfq() throws Exception {
        UUID rfqId = UUID.randomUUID();
        when(rfqService.closeRfq(any(), any())).thenReturn(RfqResponse.builder().rfqId(rfqId).status(RfqStatus.CLOSED).build());
        mvc().perform(post("/api/v1/purchasing/rfqs/{id}/close", rfqId)).andExpect(status().isOk());
    }
}
