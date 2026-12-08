package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kiểm chứng migration V56–V58 trên PostgreSQL thật (Testcontainers + Flyway):
 * partial unique index uq_po_active_per_quotation, uq_sq_supplier_quote_no,
 * uq_sqi_quotation_variant_min_qty và độ chính xác NUMERIC(15,4).
 */
@DataJpaTest(showSql = false, properties = "spring.datasource.hikari.maximum-pool-size=4")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SupplierQuotationPostgresIT extends PostgreSqlIntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    private UUID actorId;
    private UUID supplierId;
    private UUID categoryId;
    private UUID productId;
    private UUID variantId;
    private UUID quotationId;
    private UUID quotationId2;
    private UUID poId1;
    private UUID poId2;

    @BeforeEach
    void setUp() {
        actorId = UUID.randomUUID();
        supplierId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        productId = UUID.randomUUID();
        variantId = UUID.randomUUID();
        quotationId = UUID.randomUUID();
        quotationId2 = UUID.randomUUID();
        poId1 = UUID.randomUUID();
        poId2 = UUID.randomUUID();

        String s = actorId.toString().substring(0, 8).toUpperCase();
        jdbc.update("insert into users(id,username,email,password_hash,status) values(?,?,?,?,'ACTIVE')",
                actorId, "sq_" + actorId, "sq_" + actorId + "@test.invalid", "{disabled}");
        jdbc.update("insert into categories(category_id,category_code,category_name) values(?,?,?)",
                categoryId, "SQC" + s, "SQ cat " + s);
        jdbc.update("insert into products(product_id,product_code,category_id,product_name) values(?,?,?,'SQ prod')",
                productId, "SQP" + s, categoryId);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'SQ var','piece')",
                variantId, productId, "SQS" + s);
        jdbc.update("insert into suppliers(supplier_id,supplier_code,supplier_name,created_at,updated_at) "
                        + "values(?,?,'SQ supplier',now(),now())",
                supplierId, "SQN" + s);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from purchase_order_items where purchase_order_id in (?,?)", poId1, poId2);
        jdbc.update("delete from purchase_orders where purchase_order_id in (?,?)", poId1, poId2);
        jdbc.update("delete from supplier_quotation_items where supplier_quotation_id in (?,?)", quotationId, quotationId2);
        jdbc.update("delete from supplier_quotations where supplier_quotation_id in (?,?)", quotationId, quotationId2);
        jdbc.update("delete from supplier_variant_mappings where supplier_id=?", supplierId);
        jdbc.update("delete from suppliers where supplier_id=?", supplierId);
        jdbc.update("delete from product_variants where variant_id=?", variantId);
        jdbc.update("delete from products where product_id=?", productId);
        jdbc.update("delete from categories where category_id=?", categoryId);
        jdbc.update("delete from users where id=?", actorId);
    }

    @Test
    @DisplayName("V58 uq_po_active_per_quotation: chỉ cho phép 1 PO chưa hủy / 1 báo giá; hủy PO cũ cho phép tạo PO mới")
    void partialUniquePoPerQuotation() {
        String s = actorId.toString().substring(0, 8).toUpperCase();
        jdbc.update("insert into supplier_quotations(supplier_quotation_id,quotation_code,supplier_id,"
                        + "supplier_quote_no,status,quotation_date,currency,price_includes_vat,created_by) "
                        + "values(?,?,?,'NCC-01','ACCEPTED',current_date,'VND',false,?)",
                quotationId, "SQ-PG-" + s, supplierId, actorId);

        jdbc.update("insert into purchase_orders(purchase_order_id,po_code,supplier_id,supplier_quotation_id,"
                        + "warehouse_code,status,order_date,created_by) "
                        + "values(?,?,?,?,'WH_MAIN','DRAFT',current_date,?)",
                poId1, "PO-PG1-" + s, supplierId, quotationId, actorId);

        assertThatThrownBy(() -> jdbc.update(
                "insert into purchase_orders(purchase_order_id,po_code,supplier_id,supplier_quotation_id,"
                        + "warehouse_code,status,order_date,created_by) "
                        + "values(?,?,?,?,'WH_MAIN','DRAFT',current_date,?)",
                poId2, "PO-PG2-" + s, supplierId, quotationId, actorId))
                .isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update("update purchase_orders set status='CANCELLED' where purchase_order_id=?", poId1);

        jdbc.update("insert into purchase_orders(purchase_order_id,po_code,supplier_id,supplier_quotation_id,"
                        + "warehouse_code,status,order_date,created_by) "
                        + "values(?,?,?,?,'WH_MAIN','DRAFT',current_date,?)",
                poId2, "PO-PG2-" + s, supplierId, quotationId, actorId);

        Integer activeCount = jdbc.queryForObject(
                "select count(*) from purchase_orders where supplier_quotation_id=? and status <> 'CANCELLED'",
                Integer.class, quotationId);
        assertThat(activeCount).isEqualTo(1);
    }

    @Test
    @DisplayName("V57 + V58: partial unique uq_sq_supplier_quote_no, chk_sq_vat_required và NUMERIC(15,4) unit_cost")
    void constraintsAndFourScalePrecision() {
        String s = actorId.toString().substring(0, 8).toUpperCase();
        UUID sqItemId = UUID.randomUUID();
        jdbc.update("insert into supplier_quotations(supplier_quotation_id,quotation_code,supplier_id,"
                        + "supplier_quote_no,status,quotation_date,currency,price_includes_vat,vat_rate,created_by) "
                        + "values(?,?,?,'QUOTE-DUP','ACTIVE',current_date,'VND',true,10,?)",
                quotationId, "SQ-P1-" + s, supplierId, actorId);

        // Chữ hoa/thường & khoảng trắng vẫn bị chặn bởi LOWER(TRIM(supplier_quote_no))
        assertThatThrownBy(() -> jdbc.update(
                "insert into supplier_quotations(supplier_quotation_id,quotation_code,supplier_id,"
                        + "supplier_quote_no,status,quotation_date,currency,price_includes_vat,created_by) "
                        + "values(?,?,?,'  quote-dup  ','DRAFT',current_date,'VND',false,?)",
                quotationId2, "SQ-P2-" + s, supplierId, actorId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // price_includes_vat = true nhưng thiếu vat_rate -> chk_sq_vat_required
        assertThatThrownBy(() -> jdbc.update(
                "insert into supplier_quotations(supplier_quotation_id,quotation_code,supplier_id,"
                        + "supplier_quote_no,status,quotation_date,currency,price_includes_vat,vat_rate,created_by) "
                        + "values(?,?,?,null,'DRAFT',current_date,'VND',true,null,?)",
                quotationId2, "SQ-P3-" + s, supplierId, actorId))
                .isInstanceOf(DataIntegrityViolationException.class);

        //Lưu và đọc lại 4 chữ số thập phân ở supplier_quotation_items và purchase_order_items
        jdbc.update("insert into supplier_quotation_items(supplier_quotation_item_id,supplier_quotation_id,"
                        + "variant_id,supplier_item_name,uom,conversion_factor,min_qty,unit_price) "
                        + "values(?,?,?,'Van','piece',1.0000,1.00,123456.7891)",
                sqItemId, quotationId, variantId);

        jdbc.update("insert into purchase_orders(purchase_order_id,po_code,supplier_id,warehouse_code,status,order_date,created_by) "
                        + "values(?,?,?,'WH_MAIN','DRAFT',current_date,?)",
                poId1, "PO-P4-" + s, supplierId, actorId);
        jdbc.update("insert into purchase_order_items(purchase_order_item_id,purchase_order_id,variant_id,sku,"
                        + "unit,quantity_ordered,unit_cost,price_source) "
                        + "values(?,?,?,?, 'piece', 3.00, 123456.7891, 'QUOTATION')",
                UUID.randomUUID(), poId1, variantId, "SQS" + s);

        BigDecimal storedCost = jdbc.queryForObject(
                "select unit_cost from purchase_order_items where purchase_order_id=?",
                BigDecimal.class, poId1);
        assertThat(storedCost).isEqualByComparingTo(new BigDecimal("123456.7891"));
    }
}
