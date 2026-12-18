package com.aquasuite.ims.service.sales.impl;

import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class OrderModificationRefundPostgresTest extends PostgreSqlIntegrationTestSupport {
    @Autowired OrderModificationRequestServiceImpl service;
    @Autowired JdbcTemplate jdbc;
    @MockBean IamQueryService iam;
    @MockBean com.aquasuite.ims.service.catalog.CatalogLookupService catalog;

    @Test
    void paidSwapPersistsApprovedPriceAndCompletesWithoutReadingNewCatalogPrice() {
        UUID actor=UUID.randomUUID(), customer=UUID.randomUUID(), order=UUID.randomUUID(), invoice=UUID.randomUUID();
        UUID category=UUID.randomUUID(), product=UUID.randomUUID(), oldSku=UUID.randomUUID(), newSku=UUID.randomUUID();
        UUID line=UUID.randomUUID(), request=UUID.randomUUID(), requestLine=UUID.randomUUID();
        String suffix=actor.toString().substring(0,8).toUpperCase(java.util.Locale.ROOT);
        jdbc.update("insert into users(id,username,email,password_hash,status) values(?,?,?,?,'ACTIVE')", actor,"sw-"+actor,actor+"@test.invalid","{disabled-test-account}");
        jdbc.update("insert into customers(customer_id,customer_code,customer_name,phone) values(?,?,?,?)",customer,"SW-"+customer,"Test","09"+System.nanoTime());
        jdbc.update("insert into categories(category_id,category_code,category_name) values(?,?,?)",category,"SC"+suffix,"Category "+suffix);
        jdbc.update("insert into products(product_id,product_code,category_id,product_name) values(?,?,?,'Test')",product,"SP"+suffix,category);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'Old','piece')",oldSku,product,"OLD"+suffix);
        jdbc.update("insert into product_variants(variant_id,product_id,sku,variant_name,unit) values(?,?,?,'New','piece')",newSku,product,"NEW"+suffix);
        jdbc.update("insert into orders(order_id,order_code,customer_id,order_channel,order_status,payment_status,order_date,subtotal,total_amount) values(?,?,?,'COUNTER','PROCESSING','PAID',now(),100,110)",order,"SO-"+order,customer);
        jdbc.update("insert into order_items(order_item_id,order_id,variant_id,quantity,unit_price,discount_amount,line_total) values(?,?,?,1,100,0,100)",line,order,oldSku);
        jdbc.update("insert into sales_invoices(invoice_id,invoice_code,order_id,customer_id,invoice_type,issue_date,status,created_by,subtotal,tax_amount,total_amount) values(?,?,?,?,'STORE',now(),'DRAFT',?,100,10,110)",invoice,"I-"+invoice,order,customer,actor);
        jdbc.update("insert into sales_invoice_items(invoice_item_id,invoice_id,order_item_id,variant_id,quantity,unit_price,discount_amount,tax_rate,line_total) values(?,?,?,?,1,100,0,10,100)",UUID.randomUUID(),invoice,line,oldSku);
        jdbc.update("insert into transactions(transaction_id,transaction_code,transaction_type,category,customer_id,order_id,amount,payment_method,transaction_date,status,created_by) values(?,?,'RECEIPT','CUSTOMER_PAYMENT',?,?,110,'CASH',now(),'VERIFIED',?)",UUID.randomUUID(),"R-"+UUID.randomUUID(),customer,order,actor);
        jdbc.update("insert into order_modification_requests(modification_request_id,order_id,customer_id,request_type,request_status,customer_reason,requested_by) values(?,?,?,'ITEM_CHANGE','PENDING_REVIEW','Test',?)",request,order,customer,actor);
        jdbc.update("insert into order_modification_request_items(modification_request_item_id,modification_request_id,order_item_id,original_variant_id,requested_variant_id,change_action,original_quantity,unit_price_snapshot) values(?,?,?,?,?,'SWAP',1,100)",requestLine,request,line,oldSku,newSku);
        org.mockito.Mockito.when(catalog.getSkuSummary(newSku)).thenReturn(java.util.Optional.of(
                com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto.builder().variantId(newSku).sku("NEW"+suffix).productName("New").sellingPrice(new java.math.BigDecimal("200")).status("ACTIVE").build()));
        var decision=new com.aquasuite.ims.dto.sales.request.ApproveOrderModificationRequest(); decision.setDecisionNote("Approved");
        service.approve(request,decision,actor,true);
        assertThat(jdbc.queryForObject("select approved_unit_price from order_modification_request_items where modification_request_item_id=?",java.math.BigDecimal.class,requestLine)).isEqualByComparingTo("200");
        assertThat(jdbc.queryForObject("select approved_order_total from order_modification_requests where modification_request_id=?",java.math.BigDecimal.class,request)).isEqualByComparingTo("220");
        service.completeRefundOnlyCancellation(request,actor);
        assertThat(jdbc.queryForObject("select total_amount from orders where order_id=?",java.math.BigDecimal.class,order)).isEqualByComparingTo("220");
        assertThat(jdbc.queryForObject("select count(*) from order_items where order_id=? and variant_id=? and quantity=1 and unit_price=200",Integer.class,order,newSku)).isEqualTo(1);
        org.mockito.Mockito.verify(catalog,org.mockito.Mockito.times(1)).getSkuSummary(newSku);
    }

    @Test
    void refundMustBeVerifiedBeforeDraftInvoiceAndOrderAreCancelled() {
        UUID actor = UUID.randomUUID(), customer = UUID.randomUUID(), order = UUID.randomUUID();
        UUID invoice = UUID.randomUUID(), refund = UUID.randomUUID(), request = UUID.randomUUID();
        jdbc.update("insert into users(id,username,email,password_hash,status) values (?,?,?,?,'ACTIVE')", actor, "uc26-"+actor, actor+"@test.invalid", "{disabled-test-account}");
        jdbc.update("insert into customers(customer_id,customer_code,customer_name,phone) values(?,?,?,?)", customer, "C-"+customer, "UC26 Test", "09"+System.nanoTime());
        jdbc.update("insert into orders(order_id,order_code,customer_id,order_channel,order_status,payment_status,order_date,total_amount) values(?,?,?,'COUNTER','PROCESSING','PAID',now(),100)", order, "O-"+order, customer);
        jdbc.update("insert into sales_invoices(invoice_id,invoice_code,order_id,customer_id,invoice_type,issue_date,status,created_by,total_amount) values(?,?,?,?,'STORE',now(),'DRAFT',?,100)", invoice, "I-"+invoice, order, customer, actor);
        jdbc.update("insert into transactions(transaction_id,transaction_code,transaction_type,payment_type,category,customer_id,order_id,amount,payment_method,transaction_date,status,created_by) values(?,?,'EXPENSE','REFUND','CUSTOMER_REFUND',?,?,100,'ORIGINAL_PAYMENT',now(),'PENDING',?)", refund, "R-"+refund, customer, order, actor);
        jdbc.update("insert into order_modification_requests(modification_request_id,order_id,customer_id,request_type,request_status,customer_reason,requested_by,refund_transaction_id) values(?,?,?,'FULL_CANCELLATION','PENDING_CANCEL','Test',?,?)", request, order, customer, actor, refund);
        assertThatThrownBy(() -> service.completeRefundOnlyCancellation(request, actor)).isInstanceOf(AppException.class);
        assertThat(jdbc.queryForObject("select order_status from orders where order_id=?", String.class, order)).isEqualTo("PROCESSING");
        jdbc.update("update transactions set status='VERIFIED' where transaction_id=?", refund);
        service.completeRefundOnlyCancellation(request, actor);
        assertThat(jdbc.queryForObject("select order_status from orders where order_id=?", String.class, order)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from sales_invoices where invoice_id=?", String.class, invoice)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select request_status from order_modification_requests where modification_request_id=?", String.class, request)).isEqualTo("APPROVED");
    }
}
