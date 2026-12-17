package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.RestockRequest;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.purchasing.helper.*;
import com.aquasuite.ims.service.purchasing.impl.PurchaseOrderServiceImpl;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.springframework.boot.autoconfigure.ImportAutoConfiguration(org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration.class)
@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PurchaseOrderServiceImpl.class, PoCodeGenerator.class, PurchaseOrderCalculator.class,
        PurchaseOrderPdfService.class})
class PurchaseOrderBatchPostgresTest extends PostgreSqlIntegrationTestSupport {
    @Autowired PurchaseOrderService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @MockitoBean CatalogLookupService catalog;
    @MockitoBean IamQueryService iam;
    @MockitoBean InventoryService inventory;

    private CreatePurchaseOrderRequest group() {
        UUID supplier = UUID.randomUUID(), product = UUID.randomUUID(), variant = UUID.randomUUID();
        jdbc.update("insert into suppliers(supplier_id,supplier_code,supplier_name,created_at,updated_at) values(?,?,?,now(),now())",
                supplier, "S-" + supplier, "Test");
        jdbc.update("insert into categories(category_id,category_code,category_name) values(?,?,?)",
                product, "C_" + product.toString().replace("-", "").toUpperCase(), "Test " + product);
        jdbc.update("insert into products(product_id,product_code,product_name,category_id,product_type,status) values(?,?,'Test',?,'NORMAL','ACTIVE')",
                product, "P-" + product, product);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'Test','piece')",
                variant, product, "V-" + variant);
        when(catalog.getSkuSummaries(List.of(variant))).thenReturn(Map.of(variant,
                CatalogSkuSummaryDto.builder().variantId(variant).productId(product).unit("piece")
                        .sku("V-" + variant).productName("Test").status("ACTIVE").build()));
        return CreatePurchaseOrderRequest.builder().supplierId(supplier).items(List.of(
                CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest.builder()
                        .variantId(variant).unitCost(BigDecimal.TEN).quantity(BigDecimal.TWO).build())).build();
    }

    @Test
    void previewKeepsUnlinkedItemAndUsesConfirmedVariantPrice() {
        when(iam.getCurrentUserId()).thenReturn(UUID.randomUUID());
        var group = group();
        var request = new RestockRequest(group.getItems());
        assertEquals(1, service.preview(request).unassignedItems().size());
        var draft = service.createDraft(group);
        var product = draft.getItems().getFirst().getProductId();
        service.confirmPurchaseOrder(draft.getPurchaseOrderId(), List.of(product));
        em.flush();
        em.clear();
        var result = service.preview(request).groups().getFirst();
        assertEquals(group.getSupplierId(), result.supplierId());
        assertEquals(0, BigDecimal.TEN.compareTo(result.items().getFirst().sku().getLastSupplyPrice()));
    }

    @Test
    void rejectTotalOutsideDatabasePrecisionBeforeSave() {
        when(iam.getCurrentUserId()).thenReturn(UUID.randomUUID());
        var group = group();
        group.getItems().getFirst().setUnitCost(new BigDecimal("5000000000000"));
        assertThrows(AppException.class, () -> service.createDraft(group));
    }

    @Test
    void failureInSecondGroupRollsBackFirstDraft() {
        var actor = UUID.randomUUID();
        when(iam.getCurrentUserId()).thenReturn(actor);
        var first = group();
        var second = group();
        second.setSupplierId(UUID.randomUUID());
        var request = new RestockRequest.Batch(List.of(first, second));
        assertThrows(AppException.class, () -> service.createBatch(UUID.randomUUID(), request));
        em.flush();
        String count = "select count(*) from purchase_orders where created_by = ?";
        assertEquals(1, jdbc.queryForObject(count, Integer.class, actor));
        org.springframework.test.context.transaction.TestTransaction.flagForCommit();
        assertThrows(org.springframework.transaction.UnexpectedRollbackException.class,
                org.springframework.test.context.transaction.TestTransaction::end);
        assertEquals(0, jdbc.queryForObject(count, Integer.class, actor));
    }

    @Test
    void retryReturnsSameTwoDraftsAndRejectsChangedPayload() {
        when(iam.getCurrentUserId()).thenReturn(UUID.randomUUID());
        var request = new RestockRequest.Batch(List.of(group(), group()));
        var key = UUID.randomUUID();
        var orders = service.createBatch(key, request);
        em.flush();
        em.clear();
        assertEquals(2, orders.size());
        assertNotEquals(orders.getFirst().getPoCode(), orders.getLast().getPoCode());
        assertEquals(0, BigDecimal.valueOf(20).compareTo(orders.getFirst().getTotalAmount()));
        var replay = service.createBatch(key, request);
        assertEquals(orders.getFirst().getPurchaseOrderId(), replay.getFirst().getPurchaseOrderId());
        assertEquals(orders.getLast().getPurchaseOrderId(), replay.getLast().getPurchaseOrderId());
        request.groups().getFirst().setNote("changed");
        assertThrows(AppException.class, () -> service.createBatch(key, request));
    }
}
