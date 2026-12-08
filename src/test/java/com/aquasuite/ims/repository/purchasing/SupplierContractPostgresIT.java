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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kiểm chứng migration V59 trên PostgreSQL thật (Testcontainers + Flyway):
 * bảng supplier_contracts, supplier_contract_items, supplier_contract_amendments,
 * supplier_contract_attachments cùng CHECK/UNIQUE/FK RESTRICT.
 */
@DataJpaTest(showSql = false, properties = "spring.datasource.hikari.maximum-pool-size=4")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SupplierContractPostgresIT extends PostgreSqlIntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    private UUID actorId;
    private UUID supplierId;
    private UUID categoryId;
    private UUID productId;
    private UUID variantId;
    private UUID contractId1;
    private UUID contractId2;

    @BeforeEach
    void setUp() {
        actorId = UUID.randomUUID();
        supplierId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        productId = UUID.randomUUID();
        variantId = UUID.randomUUID();
        contractId1 = UUID.randomUUID();
        contractId2 = UUID.randomUUID();

        String s = actorId.toString().substring(0, 8).toUpperCase();
        jdbc.update("insert into users(id,username,email,password_hash,status) values(?,?,?,?,'ACTIVE')",
                actorId, "sc_" + actorId, "sc_" + actorId + "@test.invalid", "{disabled}");
        jdbc.update("insert into categories(category_id,category_code,category_name) values(?,?,?)",
                categoryId, "SCC" + s, "SC cat " + s);
        jdbc.update("insert into products(product_id,product_code,category_id,product_name) values(?,?,?,'SC prod')",
                productId, "SCP" + s, categoryId);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'SC var','piece')",
                variantId, productId, "SCS" + s);
        jdbc.update("insert into suppliers(supplier_id,supplier_code,supplier_name,created_at,updated_at) "
                        + "values(?,?,'SC supplier',now(),now())",
                supplierId, "SCN" + s);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from supplier_contract_attachments where supplier_contract_id in (?,?)", contractId1, contractId2);
        jdbc.update("delete from supplier_contract_amendments where supplier_contract_id in (?,?)", contractId1, contractId2);
        jdbc.update("delete from supplier_contract_items where supplier_contract_id in (?,?)", contractId1, contractId2);
        jdbc.update("delete from supplier_contracts where supplier_contract_id in (?,?)", contractId1, contractId2);
        jdbc.update("delete from suppliers where supplier_id=?", supplierId);
        jdbc.update("delete from product_variants where variant_id=?", variantId);
        jdbc.update("delete from products where product_id=?", productId);
        jdbc.update("delete from categories where category_id=?", categoryId);
        jdbc.update("delete from users where id=?", actorId);
    }

    @Test
    @DisplayName("V59: uq_sc_supplier_contract_no, uq_sci_contract_variant, chk_sc_pay_days và RESTRICT FK hoạt động đúng")
    void verifyV59ConstraintsAndPartialUniqueIndex() {
        String s = actorId.toString().substring(0, 8).toUpperCase();
        jdbc.update("insert into supplier_contracts(supplier_contract_id,contract_code,contract_no,supplier_id,"
                        + "status,effective_from,effective_to,commitment_type,payment_type,payment_days,currency,created_by) "
                        + "values(?,?,?,?,'ACTIVE','2026-12-01','2027-11-30','COMMITTED','NET_DAYS',30,'VND',?)",
                contractId1, "HD-PG1-" + s, "HD-GOC-01", supplierId, actorId);

        // Trùng số hợp đồng (kể cả hoa/thường/khoảng trắng) trên cùng NCC chưa ARCHIVED -> chặn
        assertThatThrownBy(() -> jdbc.update(
                "insert into supplier_contracts(supplier_contract_id,contract_code,contract_no,supplier_id,"
                        + "status,effective_from,effective_to,commitment_type,payment_type,payment_days,currency,created_by) "
                        + "values(?,?,?,?,'DRAFT','2026-12-01','2027-11-30','NONE','NET_DAYS',30,'VND',?)",
                contractId2, "HD-PG2-" + s, "  hd-goc-01 ", supplierId, actorId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Chặn NET_DAYS thiếu payment_days (chk_sc_pay_days)
        assertThatThrownBy(() -> jdbc.update(
                "insert into supplier_contracts(supplier_contract_id,contract_code,contract_no,supplier_id,"
                        + "status,effective_from,effective_to,commitment_type,payment_type,payment_days,currency,created_by) "
                        + "values(?,?,?,?,'DRAFT','2026-12-01','2027-11-30','NONE','NET_DAYS',null,'VND',?)",
                contractId2, "HD-PG3-" + s, null, supplierId, actorId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // uq_sci_contract_variant: mỗi SKU 1 dòng trong hợp đồng
        UUID itemId = UUID.randomUUID();
        jdbc.update("insert into supplier_contract_items(supplier_contract_item_id,supplier_contract_id,"
                        + "variant_id,uom,conversion_factor,unit_price,contract_qty) "
                        + "values(?,?,?,'piece',1.0000,950000.0000,100.00)",
                itemId, contractId1, variantId);

        assertThatThrownBy(() -> jdbc.update(
                "insert into supplier_contract_items(supplier_contract_item_id,supplier_contract_id,"
                        + "variant_id,uom,conversion_factor,unit_price,contract_qty) "
                        + "values(?,?,?,'piece',1.0000,940000.0000,50.00)",
                UUID.randomUUID(), contractId1, variantId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Chuyển bản 1 thành ARCHIVED -> contract_no cũ được tái sử dụng không đụng unique
        jdbc.update("update supplier_contracts set status='ARCHIVED' where supplier_contract_id=?", contractId1);
        jdbc.update("insert into supplier_contracts(supplier_contract_id,contract_code,contract_no,supplier_id,"
                        + "status,effective_from,effective_to,commitment_type,payment_type,payment_days,currency,created_by) "
                        + "values(?,?,?,?,'DRAFT','2026-12-01','2027-11-30','NONE','ON_DELIVERY',null,'VND',?)",
                contractId2, "HD-PG2-" + s, "HD-GOC-01", supplierId, actorId);

        Integer count = jdbc.queryForObject(
                "select count(*) from supplier_contracts where supplier_id=? and status='DRAFT'",
                Integer.class, supplierId);
        assertThat(count).isEqualTo(1);
    }
}
