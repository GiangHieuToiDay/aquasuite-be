package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.request.CreatePaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.VoucherActionReasonRequest;
import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.finance.PaymentVoucherErrorCode;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest
class PaymentVoucherGoodsReceiptPostgresTest extends PostgreSqlIntegrationTestSupport {
    @Autowired PaymentVoucherService service;
    @Autowired JdbcTemplate jdbc;
    @MockBean IamQueryService iam;
    UUID actor, supplier, po, receipt, account;
    String receiptCode;

    @BeforeEach
    void fixture() {
        actor = UUID.randomUUID(); supplier = UUID.randomUUID(); po = UUID.randomUUID();
        receipt = UUID.randomUUID(); account = UUID.randomUUID(); receiptCode = "GRN" + receipt.toString().replace("-", "");
        jdbc.update("insert into users(id,username,email,password_hash,status) values(?,?,?,?,'ACTIVE')", actor, "pv-" + actor, actor + "@test.invalid", "{disabled-test-account}");
        jdbc.update("insert into suppliers(supplier_id,supplier_code,supplier_name,created_at,updated_at) values(?,?,'Supplier',now(),now())", supplier, "S-" + supplier);
        jdbc.update("insert into purchase_orders(purchase_order_id,po_code,supplier_id,warehouse_code,status,order_date,created_by) values(?,?,?,'WH_MAIN','CONFIRMED',current_date,?)", po, "PO-" + po, supplier, actor);
        jdbc.update("insert into goods_receipts(goods_receipt_id,receipt_code,purchase_order_id,status,receipt_date,total_amount,created_by) values(?,?,?,'CONFIRMED',current_date,100,?)", receipt, receiptCode, po, actor);
        jdbc.update("insert into cash_accounts(cash_account_id,account_code,account_name,account_type,current_balance,status) values(?,?,'Test','CASH',1000,'ACTIVE')", account, "PV-" + account);
        when(iam.getCurrentUserId()).thenReturn(actor);
    }

    @AfterEach
    void cleanVoucherFixture() {
        if (actor == null) return;
        jdbc.update("delete from payment_vouchers where created_by=?", actor);
        jdbc.update("delete from goods_receipts where goods_receipt_id=?", receipt);
        jdbc.update("delete from purchase_orders where purchase_order_id=?", po);
        jdbc.update("delete from cash_accounts where cash_account_id=?", account);
        jdbc.update("delete from suppliers where supplier_id=?", supplier);
        jdbc.update("delete from users where id=?", actor);
    }

    private CreatePaymentVoucherRequest request() {
        return CreatePaymentVoucherRequest.builder().idempotencyKey(UUID.randomUUID()).sourceGoodsReceiptId(receipt)
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT).payeeType(PayeeType.SUPPLIER)
                .supplierId(supplier).cashAccountId(account).paymentMethod(VoucherPaymentMethod.CASH)
                .amount(new BigDecimal("100")).recipientName("Supplier").reason("Payment for receipt").build();
    }

    @Test
    void flywayMismatchStopsWithoutRepair(@org.junit.jupiter.api.io.TempDir java.nio.file.Path migrations) throws Exception {
        var script = migrations.resolve("V1__guard.sql");
        java.nio.file.Files.writeString(script, "CREATE TABLE guard_table (id integer);\n");
        String schema = "guard_" + UUID.randomUUID().toString().replace("-", "");
        var flyway = org.flywaydb.core.Flyway.configure()
                .dataSource(getJdbcUrl(), getUsername(), getPassword())
                .schemas(schema).locations("filesystem:" + migrations).load();
        flyway.migrate();
        int originalChecksum = jdbc.queryForObject("select checksum from " + schema + ".flyway_schema_history where version='1'", Integer.class);
        java.nio.file.Files.writeString(script, "CREATE TABLE guard_table (id bigint);\n");
        assertThatThrownBy(() -> new com.aquasuite.ims.config.FlywayConfig().flywayMigrationStrategy().migrate(flyway))
                .isInstanceOf(org.flywaydb.core.api.FlywayException.class);
        assertThat(jdbc.queryForObject("select checksum from " + schema + ".flyway_schema_history where version='1'", Integer.class))
                .isEqualTo(originalChecksum);
    }

    @Test
    void activeVoucherBlocksAnotherAndVoidPermitsReplacement() {
        var first = service.createVoucher(request());
        assertThatThrownBy(() -> service.createVoucher(request())).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException)e).getErrorCode()).isEqualTo(PaymentVoucherErrorCode.GOODS_RECEIPT_VOUCHER_EXISTS));
        jdbc.update("update payment_vouchers set status='PAID' where voucher_id=?", first.getVoucherId());
        service.voidVoucher(first.getVoucherId(), VoucherActionReasonRequest.builder().reason("Test void").build());
        var replacement = service.createVoucher(request());
        assertThat(replacement.getVoucherId()).isNotEqualTo(first.getVoucherId());
        assertThat(service.findByGoodsReceiptId(receipt)).get().extracting("voucherId").isEqualTo(replacement.getVoucherId());
    }

    @Test
    void concurrentCreatesAllowExactlyOneVoucher() throws Exception {
        var gate = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<String> action = () -> { gate.await(20, TimeUnit.SECONDS); try { service.createVoucher(request()); return "created"; }
                catch (AppException e) { return e.getErrorCode().getCode(); } };
            var a = pool.submit(action); var b = pool.submit(action);
            assertThat(List.of(a.get(40, TimeUnit.SECONDS), b.get(40, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("created", PaymentVoucherErrorCode.GOODS_RECEIPT_VOUCHER_EXISTS.getCode());
            assertThat(jdbc.queryForObject("select count(*) from payment_vouchers where source_goods_receipt_id=?", Integer.class, receipt)).isEqualTo(1);
        } finally { pool.shutdownNow(); }
    }

    @Test
    void concurrentSameKeyReplaysSameVoucher() throws Exception {
        var gate = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        var same = request();
        try {
            Callable<UUID> action = () -> { gate.await(20, TimeUnit.SECONDS); return service.createVoucher(same).getVoucherId(); };
            var a = pool.submit(action); var b = pool.submit(action);
            assertThat(a.get(40, TimeUnit.SECONDS)).isEqualTo(b.get(40, TimeUnit.SECONDS));
        } finally { pool.shutdownNow(); }
    }

    @Test
    void legacyActiveVoucherAlsoBlocksCreation() {
        var legacy = request(); legacy.setSourceGoodsReceiptId(null);
        legacy.setReason("Thanh toán tiền nhập hàng theo phiếu nhập kho " + receiptCode + " (Đơn mua cũ)");
        service.createVoucher(legacy);
        assertThatThrownBy(() -> service.createVoucher(request())).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException)e).getErrorCode()).isEqualTo(PaymentVoucherErrorCode.GOODS_RECEIPT_VOUCHER_EXISTS));
    }
}
