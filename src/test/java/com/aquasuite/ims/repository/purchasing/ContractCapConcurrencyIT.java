package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.purchasing.PurchaseOrderService;
import com.aquasuite.ims.service.purchasing.QuotationRequestService;
import com.aquasuite.ims.service.purchasing.helper.ContractEffectiveStatusResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractPriceResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery;
import com.aquasuite.ims.service.purchasing.helper.PoCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderPdfService;
import com.aquasuite.ims.service.purchasing.helper.QuotationPriceResolver;
import com.aquasuite.ims.service.purchasing.impl.PurchaseOrderServiceImpl;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Kiểm chứng đồng thời (Testcontainers PostgreSQL + Flyway V60):
 * hai giao dịch confirm đồng thời 2 PO cùng tham chiếu 1 hợp đồng nguyên tắc có hạn mức chỉ đủ cho 1 PO.
 */
@DataJpaTest(showSql = false, properties = "spring.datasource.hikari.maximum-pool-size=6")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        PurchaseOrderServiceImpl.class,
        PurchaseOrderCalculator.class,
        PurchaseOrderPdfService.class,
        PoCodeGenerator.class,
        QuotationPriceResolver.class,
        ContractEffectiveStatusResolver.class,
        ContractPriceResolver.class,
        ContractUsageQuery.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ContractCapConcurrencyIT extends PostgreSqlIntegrationTestSupport {

    @Autowired private PurchaseOrderService purchaseOrderService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager txManager;

    @MockBean private CatalogLookupService catalogApi;
    @MockBean private InventoryService inventoryApi;
    @MockBean private IamQueryService iamApi;
    @MockBean private QuotationRequestService rfqService;

    private UUID actorId;
    private UUID supplierId;
    private UUID categoryId;
    private UUID productId;
    private UUID variantId;
    private UUID contractId;
    private UUID contractItemId;
    private UUID poId1;
    private UUID poId2;

    @BeforeEach
    void setUp() {
        actorId = UUID.randomUUID();
        supplierId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        productId = UUID.randomUUID();
        variantId = UUID.randomUUID();
        contractId = UUID.randomUUID();
        contractItemId = UUID.randomUUID();
        poId1 = UUID.randomUUID();
        poId2 = UUID.randomUUID();

        String s = actorId.toString().substring(0, 8).toUpperCase();
        jdbc.update("insert into users(id,username,email,password_hash,status) values(?,?,?,?,'ACTIVE')",
                actorId, "cc_" + actorId, "cc_" + actorId + "@test.invalid", "{disabled}");
        jdbc.update("insert into categories(category_id,category_code,category_name) values(?,?,?)",
                categoryId, "CCC" + s, "CC cat " + s);
        jdbc.update("insert into products(product_id,product_code,category_id,product_name) values(?,?,?,'CC prod')",
                productId, "CCP" + s, categoryId);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'CC var','cái')",
                variantId, productId, "CCS" + s);
        jdbc.update("insert into suppliers(supplier_id,supplier_code,supplier_name,status,created_at,updated_at) "
                        + "values(?,?,'CC sup','ACTIVE',now(),now())",
                supplierId, "CCN" + s);

        LocalDate today = LocalDate.now();
        jdbc.update("insert into supplier_contracts(supplier_contract_id,contract_code,supplier_id,status,"
                        + "effective_from,effective_to,commitment_type,payment_type,payment_days,currency,created_by) "
                        + "values(?,?,?,'ACTIVE',?,?,'COMMITTED','NET_DAYS',30,'VND',?)",
                contractId, "HD-CC-" + s, supplierId, today.minusDays(5), today.plusDays(30), actorId);
        jdbc.update("insert into supplier_contract_items(supplier_contract_item_id,supplier_contract_id,variant_id,"
                        + "uom,conversion_factor,unit_price,contract_qty) values(?,?,?,'cái',1.0000,100000.0000,10.00)",
                contractItemId, contractId, variantId);

        insertDraftPo(poId1, "PO-CC1-" + s);
        insertDraftPo(poId2, "PO-CC2-" + s);

        when(iamApi.getCurrentUserId()).thenReturn(actorId);
        when(iamApi.getUserById(actorId)).thenReturn(UserSummaryDto.builder().id(actorId).fullName("Owner").build());
        when(catalogApi.getSkuSummaries(any())).thenReturn(Map.of(
                variantId, CatalogSkuSummaryDto.builder()
                        .variantId(variantId).productId(productId).sku("CCS" + s).productName("CC prod").unit("cái").status("ACTIVE").build()));
    }

    private void insertDraftPo(UUID poId, String poCode) {
        jdbc.update("insert into purchase_orders(purchase_order_id,po_code,supplier_id,supplier_contract_id,"
                        + "payment_type,payment_days,warehouse_code,status,order_date,total_amount,created_by) "
                        + "values(?,?,?,?,'NET_DAYS',30,'WH_MAIN','DRAFT',current_date,600000.00,?)",
                poId, poCode, supplierId, contractId, actorId);
        jdbc.update("insert into purchase_order_items(purchase_order_item_id,purchase_order_id,variant_id,sku,"
                        + "product_name,unit,quantity_ordered,quantity_received,unit_cost,line_total,"
                        + "source_contract_item_id,price_source,sort_order) "
                        + "values(?,?,?,'SKU','CC prod','cái',6.00,0.00,100000.0000,600000.00,?,'CONTRACT',0)",
                UUID.randomUUID(), poId, variantId, contractItemId);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from purchase_order_items where purchase_order_id in (?,?)", poId1, poId2);
        jdbc.update("delete from purchase_orders where purchase_order_id in (?,?)", poId1, poId2);
        jdbc.update("delete from supplier_products where supplier_id=?", supplierId);
        jdbc.update("delete from supplier_contract_items where supplier_contract_id=?", contractId);
        jdbc.update("delete from supplier_contracts where supplier_contract_id=?", contractId);
        jdbc.update("delete from suppliers where supplier_id=?", supplierId);
        jdbc.update("delete from product_variants where variant_id=?", variantId);
        jdbc.update("delete from products where product_id=?", productId);
        jdbc.update("delete from categories where category_id=?", categoryId);
        jdbc.update("delete from users where id=?", actorId);
    }

    @Test
    @DisplayName("V60: 2 luồng confirm đồng thời 2 PO (mỗi PO SL 6, hạn mức HĐ 10) -> đúng 1 thành công và 1 PO_CONTRACT_CAP_EXCEEDED")
    void concurrentConfirmRespectsContractCap() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        TransactionTemplate tt = new TransactionTemplate(txManager);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Throwable> t1 = () -> {
                ready.countDown();
                go.await(10, TimeUnit.SECONDS);
                try {
                    tt.executeWithoutResult(st -> purchaseOrderService.confirmPurchaseOrder(poId1));
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            };
            Callable<Throwable> t2 = () -> {
                ready.countDown();
                go.await(10, TimeUnit.SECONDS);
                try {
                    tt.executeWithoutResult(st -> purchaseOrderService.confirmPurchaseOrder(poId2));
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            };

            Future<Throwable> f1 = pool.submit(t1);
            Future<Throwable> f2 = pool.submit(t2);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<Throwable> results = List.of(
                    f1.get(30, TimeUnit.SECONDS) == null ? new RuntimeException("OK") : f1.get(),
                    f2.get(30, TimeUnit.SECONDS) == null ? new RuntimeException("OK") : f2.get());

            long okCount = results.stream().filter(t -> "OK".equals(t.getMessage())).count();
            long capExceededCount = results.stream()
                    .filter(t -> t instanceof AppException ex && ex.getErrorCode() == PurchasingErrorCode.PO_CONTRACT_CAP_EXCEEDED)
                    .count();
            assertThat(okCount).isEqualTo(1);
            assertThat(capExceededCount).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("V60: chk_po_single_source cấm gán cả supplier_quotation_id và supplier_contract_id")
    void chkPoSingleSourceRejectsBothQuotationAndContract() {
        assertThatThrownBy(() -> jdbc.update(
                "update purchase_orders set supplier_quotation_id = ? where purchase_order_id = ?",
                UUID.randomUUID(), poId1))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
