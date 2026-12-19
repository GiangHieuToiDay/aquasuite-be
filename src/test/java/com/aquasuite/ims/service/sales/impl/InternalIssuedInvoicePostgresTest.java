package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.dto.sales.request.ApproveOrderModificationRequest;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class InternalIssuedInvoicePostgresTest extends PostgreSqlIntegrationTestSupport {
    @Autowired OrderModificationRequestServiceImpl service;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.aquasuite.ims.service.finance.impl.PaymentSettlementServiceImpl settlement;
    @Autowired com.aquasuite.ims.service.finance.impl.CustomerDebtServiceImpl debts;
    @Autowired com.aquasuite.ims.service.finance.impl.FinancialReportServiceImpl reports;
    @Autowired com.aquasuite.ims.service.sales.SalesQueryService salesQuery;
    @Autowired com.aquasuite.ims.repository.sales.SalesInvoiceRepository invoices;
    @Autowired com.aquasuite.ims.service.sales.SalesInvoiceService invoiceService;
    @Autowired com.aquasuite.ims.service.fulfillment.DeliveryIssueService deliveryService;
    @MockBean IamQueryService iam;
    @MockBean com.aquasuite.ims.service.catalog.CatalogLookupService catalog;

    record Fixture(UUID actor, UUID customer, UUID category, UUID product, UUID order, UUID invoice, UUID line, UUID request) {}
    private Fixture current;

    Fixture fixture(String paymentMethod, String paid, String action) {
        UUID actor=UUID.randomUUID(), customer=UUID.randomUUID(), order=UUID.randomUUID();
        UUID category=UUID.randomUUID(), product=UUID.randomUUID(), sku=UUID.randomUUID();
        UUID invoice=UUID.randomUUID(), line=UUID.randomUUID(), request=UUID.randomUUID();
        String suffix=actor.toString().substring(0,8).toUpperCase(java.util.Locale.ROOT);
        current=new Fixture(actor,customer,category,product,order,invoice,line,request);
        jdbc.update("insert into users(id,username,email,password_hash,status) values(?,?,?,?,'ACTIVE')", actor,"iu-"+actor,actor+"@test.invalid","{disabled-test-account}");
        jdbc.update("insert into customers(customer_id,customer_code,customer_name,phone) values(?,?,?,?)",customer,"IC-"+customer,"Test","09"+System.nanoTime());
        jdbc.update("insert into categories(category_id,category_code,category_name) values(?,?,?)",category,"IC"+suffix,"Category "+suffix);
        jdbc.update("insert into products(product_id,product_code,category_id,product_name) values(?,?,?,'Test')",product,"IP"+suffix,category);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'Old','piece')",sku,product,"IS"+suffix);
        jdbc.update("insert into orders(order_id,order_code,customer_id,order_channel,order_status,payment_method,payment_status,order_date,subtotal,total_amount) values(?,?,?,'COUNTER','PROCESSING',?,?,now(),200,220)",order,"IO-"+order,customer,paymentMethod,new BigDecimal(paid).compareTo(new BigDecimal("220"))>=0?"PAID":new BigDecimal(paid).signum()>0?"PARTIALLY_PAID":"UNPAID");
        jdbc.update("insert into order_items(order_item_id,order_id,variant_id,quantity,unit_price,discount_amount,line_total) values(?,?,?,2,100,0,200)",line,order,sku);
        jdbc.update("insert into sales_invoices(invoice_id,invoice_code,order_id,customer_id,invoice_type,issue_date,status,created_by,subtotal,tax_amount,total_amount) values(?,?,?,?,'STORE',now(),'ISSUED',?,200,20,220)",invoice,"II-"+invoice,order,customer,actor);
        jdbc.update("insert into sales_invoice_items(invoice_item_id,invoice_id,order_item_id,variant_id,quantity,unit_price,discount_amount,tax_rate,line_total) values(?,?,?,?,2,100,0,10,200)",UUID.randomUUID(),invoice,line,sku);
        if(new BigDecimal(paid).signum()>0) jdbc.update("insert into transactions(transaction_id,transaction_code,transaction_type,category,customer_id,order_id,amount,payment_method,transaction_date,status,created_by) values(?,?,'RECEIPT','CUSTOMER_PAYMENT',?,?,?,'CASH',now(),'VERIFIED',?)",UUID.randomUUID(),"IR-"+UUID.randomUUID(),customer,order,new BigDecimal(paid),actor);
        jdbc.update("insert into order_modification_requests(modification_request_id,order_id,customer_id,request_type,request_status,customer_reason,requested_by) values(?,?,?,?,'PENDING_REVIEW','Test',?)",request,order,customer,action.equals("CANCEL")?"FULL_CANCELLATION":"ITEM_CHANGE",actor);
        if(!action.equals("CANCEL")) jdbc.update("insert into order_modification_request_items(modification_request_item_id,modification_request_id,order_item_id,original_variant_id,change_action,original_quantity,requested_quantity,unit_price_snapshot) values(?,?,?,?, 'REDUCE',2,1,100)",UUID.randomUUID(),request,line,sku);
        return current;
    }
    @org.junit.jupiter.api.AfterEach
    void cleanOwnFixture() {
        if (current == null) return;
        UUID order=current.order;
        jdbc.update("delete from payment_invoice_allocations where order_id=?",order);
        jdbc.update("delete from payment_receipt_refund_settlements where source_order_id=?",order);
        jdbc.update("delete from order_modification_requests where order_id=?",order);
        jdbc.update("delete from deliveries where order_id=?",order);
        jdbc.update("delete from transactions where order_id=?",order);
        jdbc.update("delete from sales_invoice_items where invoice_id in (select invoice_id from sales_invoices where order_id=?)",order);
        jdbc.update("delete from sales_invoices where order_id=? and invoice_type='INTERNAL_REPLACEMENT'",order);
        jdbc.update("delete from sales_invoices where order_id=?",order);
        jdbc.update("delete from order_items where order_id=?",order);
        jdbc.update("delete from orders where order_id=?",order);
        jdbc.update("delete from inventories where variant_id in (select variant_id from product_variants where product_id=?)",current.product);
        jdbc.update("delete from product_variants where product_id=?",current.product);
        jdbc.update("delete from products where product_id=?",current.product);
        jdbc.update("delete from categories where category_id=?",current.category);
        jdbc.update("delete from customers where customer_id=?",current.customer);
        jdbc.update("delete from users where id=?",current.actor);
    }

    void approve(Fixture f) { var body=new ApproveOrderModificationRequest(); body.setDecisionNote("Approved"); service.approve(f.request,body,f.actor,true); }
    String status(Fixture f) { return jdbc.queryForObject("select request_status from order_modification_requests where modification_request_id=?",String.class,f.request); }

    @Test void unpaidReductionRetainsOriginalAndCreatesSeparateInternalInvoice() {
        Fixture f=fixture("CASH","0","REDUCE"); approve(f);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select status from sales_invoices where invoice_id=?",String.class,f.invoice)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select quantity from sales_invoice_items where invoice_id=?",BigDecimal.class,f.invoice)).isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject("select total_amount from sales_invoices where original_invoice_id=? and invoice_type='INTERNAL_REPLACEMENT' and status='ISSUED'",BigDecimal.class,f.invoice)).isEqualByComparingTo("110");
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("110");
    }
    @Test void creditReductionUpdatesOrderWithoutRefund() {
        Fixture f=fixture("CREDIT","0","REDUCE"); approve(f);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("110");
        assertThat(jdbc.queryForObject("select count(*) from transactions where order_id=? and category='CUSTOMER_REFUND'",Integer.class,f.order)).isZero();
    }
    @Test void paidReductionWaitsForRefundBeforeReplacingInvoice() {
        Fixture f=fixture("CASH","220","REDUCE"); approve(f);
        assertThat(status(f)).isEqualTo("PENDING_CANCEL");
        UUID refund=jdbc.queryForObject("select refund_transaction_id from order_modification_requests where modification_request_id=?",UUID.class,f.request);
        assertThat(jdbc.queryForObject("select amount from transactions where transaction_id=?",BigDecimal.class,refund)).isEqualByComparingTo("110");
        assertThatThrownBy(() -> service.completeRefundOnlyCancellation(f.request,f.actor)).isInstanceOf(AppException.class);
        assertThat(jdbc.queryForObject("select status from sales_invoices where invoice_id=?",String.class,f.invoice)).isEqualTo("ISSUED");
        settlement.confirmCustomerRefundPaid(refund,f.actor,"TEST-REDUCE");
        service.completeRefundOnlyCancellation(f.request,f.actor);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("110");
        UUID customer=jdbc.queryForObject("select customer_id from orders where order_id=?",UUID.class,f.order);
        assertThat(debts.detail(customer).summary().outstandingBalance()).isEqualByComparingTo("0");
    }
    @Test void unpaidCancellationCancelsIssuedInvoiceButKeepsLines() {
        Fixture f=fixture("CASH","0","CANCEL"); approve(f);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select order_status from orders where order_id=?",String.class,f.order)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from sales_invoices where invoice_id=?",String.class,f.invoice)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select count(*) from sales_invoice_items where invoice_id=?",Integer.class,f.invoice)).isEqualTo(1);
    }

    @Test void paidCancellationWaitsForRefundAndKeepsInvoiceHistory() {
        Fixture f=fixture("CASH","100","CANCEL"); approve(f);
        assertThat(status(f)).isEqualTo("PENDING_CANCEL");
        UUID refund=jdbc.queryForObject("select refund_transaction_id from order_modification_requests where modification_request_id=?",UUID.class,f.request);
        assertThat(jdbc.queryForObject("select amount from transactions where transaction_id=?",BigDecimal.class,refund)).isEqualByComparingTo("100");
        assertThatThrownBy(() -> service.completeRefundOnlyCancellation(f.request,f.actor)).isInstanceOf(AppException.class);
        settlement.confirmCustomerRefundPaid(refund,f.actor,"TEST-REFUND");
        service.completeRefundOnlyCancellation(f.request,f.actor);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select order_status from orders where order_id=?",String.class,f.order)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from sales_invoices where invoice_id=?",String.class,f.invoice)).isEqualTo("CANCELLED");
    }
    @Test void draftDeliveryBlocksApprovalWithoutChangingInvoice() {
        Fixture f=fixture("CASH","0","REDUCE"); UUID delivery=UUID.randomUUID();
        jdbc.update("insert into deliveries(delivery_id,delivery_code,order_id,warehouse_code,delivery_status,recipient_name,recipient_phone,delivery_address,created_by,sales_invoice_id) values(?,?,?,'WH_MAIN','DRAFT','Test','0900000000','Test',?,?)",delivery,"ID-"+delivery,f.order,f.actor,f.invoice);
        assertThatThrownBy(() -> approve(f)).isInstanceOf(AppException.class).hasMessageContaining("đợt giao");
        assertThat(status(f)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject("select status from sales_invoices where invoice_id=?",String.class,f.invoice)).isEqualTo("ISSUED");
    }
    @Test void incompleteElectronicLinkBlocksApproval() {
        Fixture f=fixture("CASH","0","REDUCE");
        jdbc.update("update sales_invoices set provider_invoice_id='partial-link' where invoice_id=?",f.invoice);
        assertThatThrownBy(() -> approve(f)).isInstanceOf(AppException.class);
        assertThat(status(f)).isEqualTo("PENDING_REVIEW");
    }
    @Test void simultaneousApprovalCreatesOnlyOneReplacement() throws Exception {
        Fixture f=fixture("CASH","0","REDUCE");
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        var start=new java.util.concurrent.CountDownLatch(1);
        try {
            java.util.concurrent.Callable<Boolean> action=() -> { start.await(); try { approve(f); return true; } catch (AppException ex) { return false; } };
            var a=pool.submit(action); var b=pool.submit(action); start.countDown();
            assertThat(java.util.List.of(a.get(30,java.util.concurrent.TimeUnit.SECONDS),b.get(30,java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
            assertThat(jdbc.queryForObject("select count(*) from sales_invoices where original_invoice_id=? and invoice_type='INTERNAL_REPLACEMENT'",Integer.class,f.invoice)).isEqualTo(1);
        } finally { pool.shutdownNow(); }
    }

    @Test void paidSwapUsesApprovedPriceAtCompletion() {
        Fixture f=fixture("CASH","100","REDUCE"); UUID newVariant=UUID.randomUUID();
        UUID product=jdbc.queryForObject("select product_id from product_variants where variant_id=(select variant_id from order_items where order_item_id=?)",UUID.class,f.line);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'New','piece')",newVariant,product,"NEWSKU"+newVariant);
        jdbc.update("update order_modification_request_items set change_action='SWAP',requested_quantity=null,requested_variant_id=? where modification_request_id=?",newVariant,f.request);
        org.mockito.Mockito.when(catalog.getSkuSummary(newVariant)).thenReturn(java.util.Optional.of(
                com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto.builder().variantId(newVariant).sku("NEW-SKU").productName("New").sellingPrice(new BigDecimal("150")).status("ACTIVE").build()));
        approve(f); assertThat(status(f)).isEqualTo("PENDING_CANCEL");
        service.completeRefundOnlyCancellation(f.request,f.actor);
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("330");
        assertThat(jdbc.queryForObject("select count(*) from sales_invoice_items i join sales_invoices h on h.invoice_id=i.invoice_id where h.original_invoice_id=? and h.status='ISSUED' and i.variant_id=? and i.unit_price=150",Integer.class,f.invoice,newVariant)).isEqualTo(1);
        org.mockito.Mockito.verify(catalog,org.mockito.Mockito.times(1)).getSkuSummary(newVariant);
    }
    @Test void reductionAcrossMultipleIssuedBatchesAvoidsEmptyActiveInvoices() {
        Fixture f=fixture("CASH","0","REDUCE"); UUID second=UUID.randomUUID();
        UUID customer=jdbc.queryForObject("select customer_id from orders where order_id=?",UUID.class,f.order);
        UUID variant=jdbc.queryForObject("select variant_id from order_items where order_item_id=?",UUID.class,f.line);
        jdbc.update("update sales_invoices set subtotal=100,tax_amount=10,total_amount=110 where invoice_id=?",f.invoice);
        jdbc.update("update sales_invoice_items set quantity=1,line_total=100 where invoice_id=?",f.invoice);
        jdbc.update("insert into sales_invoices(invoice_id,invoice_code,order_id,customer_id,invoice_type,issue_date,status,created_by,subtotal,tax_amount,total_amount) values(?,?,?,?,'PROJECT',now(),'ISSUED',?,100,10,110)",second,"I2-"+second,f.order,customer,f.actor);
        jdbc.update("insert into sales_invoice_items(invoice_item_id,invoice_id,order_item_id,variant_id,quantity,unit_price,discount_amount,tax_rate,line_total) values(?,?,?,?,1,100,0,10,100)",UUID.randomUUID(),second,f.line,variant);
        approve(f);
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("110");
        assertThat(jdbc.queryForObject("select count(*) from sales_invoices where order_id=? and invoice_type='INTERNAL_REPLACEMENT' and status='ISSUED'",Integer.class,f.order)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from sales_invoices where invoice_id in (?,?) and status='CANCELLED'",Integer.class,f.invoice,second)).isEqualTo(2);
    }

    @Test void replacementPreservesAgingWhenOriginalHasNoDueDate() {
        Fixture f = fixture("CASH", "0", "REDUCE");
        jdbc.update("update sales_invoices set issue_date=now()-interval '45 days', due_date=null where invoice_id=?", f.invoice);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var before = reports.getDebtAgingReport("AR", today).rows().stream()
                .filter(row -> f.customer.equals(row.partnerId())).findFirst().orElseThrow();
        approve(f);
        var after = reports.getDebtAgingReport("AR", today).rows().stream()
                .filter(row -> f.customer.equals(row.partnerId())).findFirst().orElseThrow();
        assertThat(after.earliestDueDate()).isEqualTo(before.earliestDueDate());
        assertThat(after.earliestDueDate()).isEqualTo(today.minusDays(45));
        assertThat(after.totalRemaining()).isEqualByComparingTo("110");
    }

    @Test void debtAndAgingUseTheReplacementWithoutDoubleCounting() {
        Fixture f=fixture("CASH","0","REDUCE");
        UUID customer=jdbc.queryForObject("select customer_id from orders where order_id=?",UUID.class,f.order);
        approve(f);
        assertThat(debts.detail(customer).summary().outstandingBalance()).isEqualByComparingTo("110");
        var row=reports.getDebtAgingReport("AR",java.time.LocalDate.now()).rows().stream()
                .filter(x -> customer.equals(x.partnerId())).findFirst().orElseThrow();
        assertThat(row.totalRemaining()).isEqualByComparingTo("110");
        var today=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var pnl=reports.getPnlDrilldown("01",today,today).stream().filter(item -> f.order.equals(item.documentId())).findFirst().orElseThrow();
        assertThat(pnl.amount()).isEqualByComparingTo("100");
        assertThat(invoices.findIssuedDeliveryHeaders(f.order)).hasSize(1);
        UUID active=jdbc.queryForObject("select invoice_id from sales_invoices where original_invoice_id=? and status='ISSUED'",UUID.class,f.invoice);
        assertThat(salesQuery.getOrderPaymentInfo(f.order).orElseThrow().storeInvoiceId()).isEqualTo(active);
    }
    @Test void legacyAllocationBlocksChangeAndIsPreserved() {
        Fixture f=fixture("CASH","100","REDUCE");
        UUID receipt=jdbc.queryForObject("select transaction_id from transactions where order_id=? and transaction_type='RECEIPT'",UUID.class,f.order);
        jdbc.update("insert into payment_invoice_allocations(allocation_id,allocation_request_id,transaction_id,order_id,invoice_id,allocated_amount,allocated_by) values(?,?,?,?,?,10,?)",UUID.randomUUID(),UUID.randomUUID(),receipt,f.order,f.invoice,f.actor);
        assertThatThrownBy(() -> approve(f)).isInstanceOf(AppException.class).hasMessageContaining("phân bổ");
        assertThat(status(f)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject("select count(*) from payment_invoice_allocations where invoice_id=? and allocation_status='ACTIVE'",Integer.class,f.invoice)).isEqualTo(1);
    }

    @Test void creditIncreaseWithoutLimitIsRejectedBeforeInvoiceChanges() {
        Fixture f=fixture("CREDIT","0","REDUCE"); UUID newVariant=UUID.randomUUID();
        UUID product=jdbc.queryForObject("select product_id from product_variants where variant_id=(select variant_id from order_items where order_item_id=?)",UUID.class,f.line);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'New','piece')",newVariant,product,"CRSKU"+newVariant);
        jdbc.update("update order_modification_request_items set change_action='SWAP',requested_quantity=null,requested_variant_id=? where modification_request_id=?",newVariant,f.request);
        org.mockito.Mockito.when(catalog.getSkuSummary(newVariant)).thenReturn(java.util.Optional.of(
                com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto.builder().variantId(newVariant).sku("CR-SKU").productName("New").sellingPrice(new BigDecimal("150")).status("ACTIVE").build()));
        assertThatThrownBy(() -> approve(f)).isInstanceOf(AppException.class);
        assertThat(status(f)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject("select status from sales_invoices where invoice_id=?",String.class,f.invoice)).isEqualTo("ISSUED");
        assertThat(jdbc.queryForObject("select count(*) from sales_invoices where original_invoice_id=?",Integer.class,f.invoice)).isZero();
    }

    @Test void onlyActiveInternalReplacementCanBeLinkedToElectronicInvoice() {
        Fixture f=fixture("CASH","0","REDUCE");
        org.mockito.Mockito.when(iam.getCurrentUserId()).thenReturn(f.actor);
        var link=new com.aquasuite.ims.dto.sales.request.LinkElectronicInvoiceRequest("MANUAL","external-"+f.invoice,"1C26TAA",java.time.OffsetDateTime.now().minusSeconds(1));
        assertThatThrownBy(() -> invoiceService.linkElectronicInvoice(f.invoice,link)).isInstanceOf(AppException.class);
        approve(f);
        UUID replacement=jdbc.queryForObject("select invoice_id from sales_invoices where original_invoice_id=? and status='ISSUED'",UUID.class,f.invoice);
        assertThatThrownBy(() -> invoiceService.linkElectronicInvoice(f.invoice,link)).isInstanceOf(AppException.class);
        invoiceService.linkElectronicInvoice(replacement,link);
        assertThat(jdbc.queryForObject("select provider_invoice_id from sales_invoices where invoice_id=?",String.class,replacement)).isEqualTo("external-"+f.invoice);
        UUID customer=jdbc.queryForObject("select customer_id from orders where order_id=?",UUID.class,f.order);
        assertThat(debts.detail(customer).summary().outstandingBalance()).isEqualByComparingTo("110");
        assertThat(debts.detail(customer).summary().issuedInvoiceReceivable()).isEqualByComparingTo("110");
    }

    @Test void concurrentElectronicLinkAndApprovalNeverLinkRetiredInvoice() throws Exception {
        Fixture f=fixture("CASH","0","REDUCE");
        org.mockito.Mockito.when(iam.getCurrentUserId()).thenReturn(f.actor);
        var body=new com.aquasuite.ims.dto.sales.request.LinkElectronicInvoiceRequest("MANUAL","ext-"+f.invoice,"1C26TAA",java.time.OffsetDateTime.now().minusSeconds(1));
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2); var start=new java.util.concurrent.CountDownLatch(1);
        try {
            var approval=pool.submit(() -> { start.await(); try { approve(f); return true; } catch (RuntimeException ex) { return false; } });
            var linking=pool.submit(() -> { start.await(); try { invoiceService.linkElectronicInvoice(f.invoice,body); return true; } catch (RuntimeException ex) { return false; } });
            start.countDown(); boolean approved=approval.get(30,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(linking.get(30,java.util.concurrent.TimeUnit.SECONDS)).isFalse();
            assertThat(approved).isTrue();
            assertThat(jdbc.queryForObject("select count(*) from sales_invoices where invoice_id=? and provider_invoice_id is not null",Integer.class,f.invoice)).isZero();
            assertThat(jdbc.queryForObject("select count(*) from sales_invoices where original_invoice_id=? and status='ISSUED'",Integer.class,f.invoice)).isEqualTo(1);
        } finally { pool.shutdownNow(); }
    }

    @Test void reductionProratesInvoiceDiscountAndPreservesTaxRate() {
        Fixture f=fixture("CASH","0","REDUCE");
        jdbc.update("update orders set discount_amount=40,total_amount=176 where order_id=?",f.order);
        jdbc.update("update sales_invoices set discount_amount=40,tax_amount=16,total_amount=176 where invoice_id=?",f.invoice);
        approve(f);
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("88");
        assertThat(jdbc.queryForObject("select discount_amount from sales_invoices where original_invoice_id=? and status='ISSUED'",BigDecimal.class,f.invoice)).isEqualByComparingTo("20");
        assertThat(jdbc.queryForObject("select tax_amount from sales_invoices where original_invoice_id=? and status='ISSUED'",BigDecimal.class,f.invoice)).isEqualByComparingTo("8");
    }

    @Test void cancelledHistoricalElectronicInvoiceDoesNotBlockActiveUnlinkedInvoice() {
        Fixture f=fixture("CASH","0","REDUCE"); UUID old=UUID.randomUUID();
        UUID customer=jdbc.queryForObject("select customer_id from orders where order_id=?",UUID.class,f.order);
        jdbc.update("insert into sales_invoices(invoice_id,invoice_code,order_id,customer_id,invoice_type,issue_date,status,created_by,provider_invoice_id,signed_at,total_amount) values(?,?,?,?,'PROJECT',now(),'CANCELLED',?,'old-electronic',now(),0)",old,"IH-"+old,f.order,customer,f.actor);
        approve(f);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select provider_invoice_id from sales_invoices where invoice_id=?",String.class,old)).isEqualTo("old-electronic");
        assertThat(jdbc.queryForObject("select count(*) from sales_invoices where original_invoice_id=? and status='ISSUED'",Integer.class,f.invoice)).isEqualTo(1);
    }

    @Test void missingLinesOnAnotherInvoiceAreRejectedBeforeCreatingRefund() {
        Fixture f=fixture("CASH","220","REDUCE"); UUID bad=UUID.randomUUID();
        UUID customer=jdbc.queryForObject("select customer_id from orders where order_id=?",UUID.class,f.order);
        jdbc.update("insert into sales_invoices(invoice_id,invoice_code,order_id,customer_id,invoice_type,issue_date,status,created_by,total_amount) values(?,?,?,?,'PROJECT',now(),'ISSUED',?,0)",bad,"BAD-"+bad,f.order,customer,f.actor);
        assertThatThrownBy(() -> approve(f)).isInstanceOf(AppException.class).hasMessageContaining("thiếu dòng hàng");
        assertThat(status(f)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject("select count(*) from transactions where order_id=? and category='CUSTOMER_REFUND'",Integer.class,f.order)).isZero();
    }

    @Test void creditIncreaseWithinAvailableLimitSucceeds() {
        Fixture f=fixture("CREDIT","0","REDUCE"); UUID newVariant=UUID.randomUUID();
        jdbc.update("update customers set customer_type='RETAIL',status='ACTIVE',credit_limit=1000,credit_term_days=30 where customer_id=?",f.customer);
        UUID product=jdbc.queryForObject("select product_id from product_variants where variant_id=(select variant_id from order_items where order_item_id=?)",UUID.class,f.line);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'New','piece')",newVariant,product,"OKSKU"+newVariant);
        jdbc.update("update order_modification_request_items set change_action='SWAP',requested_quantity=null,requested_variant_id=? where modification_request_id=?",newVariant,f.request);
        org.mockito.Mockito.when(catalog.getSkuSummary(newVariant)).thenReturn(java.util.Optional.of(
                com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto.builder().variantId(newVariant).sku("OK-SKU").productName("New").sellingPrice(new BigDecimal("150")).status("ACTIVE").build()));
        approve(f);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("330");
        assertThat(debts.detail(f.customer).summary().outstandingBalance()).isEqualByComparingTo("330");
    }

    @Test void onlineProcessingOrderCanReduceIssuedInternalInvoice() {
        Fixture f=fixture("CASH","0","REDUCE");
        jdbc.update("update orders set order_channel='ONLINE' where order_id=?",f.order);
        approve(f);
        assertThat(status(f)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",BigDecimal.class,f.order)).isEqualByComparingTo("110");
    }
    @Test void creditOrderCanCancelWithoutCreatingRefund() {
        Fixture f=fixture("CREDIT","0","CANCEL"); approve(f);
        assertThat(jdbc.queryForObject("select order_status from orders where order_id=?",String.class,f.order)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select count(*) from transactions where order_id=? and category='CUSTOMER_REFUND'",Integer.class,f.order)).isZero();
        assertThat(debts.detail(f.customer).summary().outstandingBalance()).isEqualByComparingTo("0");
    }

    @Test void providerOnlyElectronicDataBlocksChange() {
        Fixture f=fixture("CASH","0","REDUCE");
        jdbc.update("update sales_invoices set provider_code='MANUAL' where invoice_id=?",f.invoice);
        assertThatThrownBy(() -> approve(f)).isInstanceOf(AppException.class);
        assertThat(status(f)).isEqualTo("PENDING_REVIEW");
    }

    @Test void deliveryCanUseReplacementAndCannotUseRetiredInvoice() {
        Fixture f=fixture("CASH","0","REDUCE"); approve(f);
        UUID variant=jdbc.queryForObject("select variant_id from order_items where order_item_id=?",UUID.class,f.line);
        UUID replacement=jdbc.queryForObject("select invoice_id from sales_invoices where original_invoice_id=? and status='ISSUED'",UUID.class,f.invoice);
        jdbc.update("insert into inventories(inventory_id,variant_id,warehouse_code,on_hand_qty,reserved_qty,minimum_qty,updated_at) values(?,?,'WH_MAIN',20,0,0,now())",UUID.randomUUID(),variant);
        org.mockito.Mockito.when(iam.getCurrentUser()).thenReturn(com.aquasuite.ims.dto.iam.response.UserSummaryDto.builder().id(f.actor).roles(java.util.List.of("ACCOUNTANT")).build());
        org.mockito.Mockito.when(catalog.getSkuSummary(variant)).thenReturn(java.util.Optional.of(
                com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto.builder().variantId(variant).sku("TEST").serialTracking(false).build()));
        var request=new com.aquasuite.ims.dto.fulfillment.request.DeliveryIssueRequest(UUID.randomUUID(),"WH_MAIN","Test","0900000000","Test",java.time.OffsetDateTime.now().plusDays(1),BigDecimal.ZERO,null,java.util.List.of(new com.aquasuite.ims.dto.fulfillment.request.DeliveryIssueRequest.Line(f.line,BigDecimal.ONE)));
        assertThatThrownBy(() -> deliveryService.create(f.invoice,com.aquasuite.ims.service.fulfillment.DeliveryIssueService.DraftSource.INVOICE,request)).isInstanceOf(AppException.class);
        var delivery=deliveryService.create(replacement,com.aquasuite.ims.service.fulfillment.DeliveryIssueService.DraftSource.INVOICE,request);
        assertThat(delivery.salesInvoiceId()).isEqualTo(replacement);
        deliveryService.cancel(delivery.deliveryId());
    }
}
