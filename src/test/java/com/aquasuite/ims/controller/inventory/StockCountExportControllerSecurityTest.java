package com.aquasuite.ims.controller.inventory;

import com.aquasuite.ims.dto.inventory.request.StockCountExportRequest;
import com.aquasuite.ims.dto.inventory.response.StockCountExportResult;
import com.aquasuite.ims.dto.inventory.response.StockCountResponse;
import com.aquasuite.ims.exception.GlobalExceptionHandler;
import com.aquasuite.ims.security.AccessAuthenticationConverter;
import com.aquasuite.ims.security.AuthSecurityConfig;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.StockCountExportService;
import com.aquasuite.ims.service.inventory.StockCountService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = StockCountController.class, excludeFilters = @ComponentScan.Filter(
        type = FilterType.ASSIGNABLE_TYPE,
        classes = {AuthSecurityConfig.class, AccessAuthenticationConverter.class}))
@Import({GlobalExceptionHandler.class, InventoryControllerSecurityTest.TestSecurityConfig.class})
class StockCountExportControllerSecurityTest {
    private static final String STOCK_COUNTS = "/api/v1/inventory/stock-counts";
    private static final String PATH = STOCK_COUNTS + "/export";

    @Autowired private MockMvc mvc;
    @MockBean private IamQueryService iam;
    @MockBean private StockCountService stockCounts;
    @MockBean private StockCountExportService exports;

    @Test
    @WithMockUser(roles = "ACCOUNTANT")
    void downloadBindsDefaultsAndReturnsAnAttachment() throws Exception {
        UUID actor = UUID.randomUUID();
        when(iam.getCurrentUserId()).thenReturn(actor);
        var request = new StockCountExportRequest(null, null, null, null, false, null, false);
        when(exports.export(request, actor))
                .thenReturn(new StockCountExportResult("count.xlsx", new byte[]{1, 2, 3}));

        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"count.xlsx\""))
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}));
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void rejectsOtherRolesBeforeCallingTheExportService() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isForbidden());
        verifyNoInteractions(exports);
    }

    @Test
    @WithMockUser(roles = "SALES_STAFF")
    void rejectsOtherRolesFromReadingOrChangingStockCounts() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(get(STOCK_COUNTS)).andExpect(status().isForbidden());
        mvc.perform(get(STOCK_COUNTS + "/{id}", id)).andExpect(status().isForbidden());
        mvc.perform(post(STOCK_COUNTS + "/{id}/approve", id)).andExpect(status().isForbidden());
        mvc.perform(post(STOCK_COUNTS + "/{id}/cancel", id)).andExpect(status().isForbidden());
        verifyNoInteractions(stockCounts);
    }

    @Test
    @WithMockUser(roles = "SHOP_OWNER")
    void shopOwnerCanReadStockCountDetails() throws Exception {
        UUID id = UUID.randomUUID();
        when(stockCounts.getStockCountDetail(id)).thenReturn(StockCountResponse.builder().stockCountId(id).build());

        mvc.perform(get(STOCK_COUNTS + "/{id}", id)).andExpect(status().isOk());
    }

    @Test
    void rejectsAnUnauthenticatedDownload() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        verifyNoInteractions(exports);
    }
}
