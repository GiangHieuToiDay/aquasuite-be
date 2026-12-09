package com.aquasuite.ims.controller.sales;

import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.integration.fulfillment.DeliveryPhotoStorage;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One real HTTP/PostgreSQL workflow; IAM identity and photo storage are isolated test adapters. */
@SpringBootTest(properties = "aquasuite.reservations.retry-enabled=false")
@AutoConfigureMockMvc
class ComboDepositDeliveryWorkflowHttpIT extends PostgreSqlIntegrationTestSupport {
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @MockBean IamQueryService iam;
    @MockBean DeliveryPhotoStorage photos;

    private String role = "SHOP_OWNER";

    private JsonNode call(MockHttpServletRequestBuilder request, Object body, int expected) throws Exception {
        request.with(user("workflow").roles(role));
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        var result = http.perform(request).andExpect(status().is(expected)).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).path("data");
    }

    private void identity(UUID id, String asRole) {
        role = asRole;
        when(iam.getCurrentUserId()).thenReturn(id);
        when(iam.getCurrentUser()).thenReturn(UserSummaryDto.builder().id(id).status("ACTIVE")
                .roles(List.of(asRole)).build());
    }

    @ParameterizedTest(name = "full workflow with explicit stock synchronization = {0}")
    @ValueSource(booleans = {false, true})
    void createdAndEditedComboFlowsThroughQuotedDepositReservationAndPhotoDelivery(boolean explicitSynchronization) throws Exception {
        UUID owner = UUID.randomUUID(), accountant = UUID.randomUUID(), shipper = UUID.randomUUID();
        for (UUID id : List.of(owner, accountant, shipper)) {
            jdbc.update("INSERT INTO users(id,username,email,password_hash,status) VALUES (?,?,?,?,'ACTIVE')",
                    id, "flow-" + id, id + "@example.invalid", "{disabled-test-account}");
        }
        identity(owner, "SHOP_OWNER");
        when(iam.getUserById(shipper)).thenReturn(UserSummaryDto.builder().id(shipper)
                .status("ACTIVE").roles(List.of("SHIPPER")).build());
        UUID customer = UUID.randomUUID(), category = UUID.randomUUID();
        jdbc.update("INSERT INTO customers(customer_id,customer_code,customer_name,phone) VALUES (?,?,'Workflow customer',?)",
                customer, "FLOW-" + customer, String.format("09%08d", Math.floorMod(customer.hashCode(),100000000)));
        jdbc.update("INSERT INTO categories(category_id,category_code,category_name) VALUES (?,?,?)",
                category, "FLOW_" + category.toString().replace("-", "").toUpperCase(), "Workflow " + category);
        List<UUID> variants = new ArrayList<>();
        for (int n = 0; n < 2; n++) {
            UUID product = UUID.randomUUID(), variant = UUID.randomUUID();
            variants.add(variant);
            jdbc.update("INSERT INTO products(product_id,product_code,category_id,product_name,status) VALUES (?,?,?,'Workflow component','ACTIVE')",
                    product, "FLOW-P-" + product, category);
            jdbc.update("INSERT INTO product_variants(variant_id,product_id,sku,variant_name,unit,cost_price,selling_price,status) VALUES (?,?,?,'Workflow SKU','cai',200000,1500000,'ACTIVE')",
                    variant, product, "FLOW-SKU-" + variant);
            jdbc.update("INSERT INTO inventories(inventory_id,variant_id,warehouse_code,on_hand_qty,reserved_qty,updated_at) VALUES (?,?,'WH_MAIN',10,0,now())",
                    UUID.randomUUID(), variant);
        }
        Map<String,Object> bundleBody = new HashMap<>(Map.of("productCode", "FLOW-COMBO-" + UUID.randomUUID(),
                "name", "Workflow original", "packagePrice", 1800000,
                "items", variants.stream().map(v -> Map.of("variantId",v,"quantity",1)).toList()));
        var created = call(post("/api/v1/catalog/bundle/admin"), bundleBody, 201);
        String bundleId = created.path("bundleId").asText();
        bundleBody.put("expectedVersion",created.path("version").asLong());
        bundleBody.put("name","Workflow edited");
        bundleBody.put("packagePrice",2000000);
        var edited = call(put("/api/v1/catalog/bundle/admin/" + bundleId),bundleBody,200);
        assertThat(edited.path("name").asText()).isEqualTo("Workflow edited");
        assertThat(edited.path("packagePrice").decimalValue()).isEqualByComparingTo("2000000");
        assertThat(edited.path("version").asLong()).isGreaterThan(created.path("version").asLong());

        String quotes = "/api/v1/sales/quotations";
        var quotation = call(post(quotes), Map.of("customerId",customer,"projectName","Workflow project",
                "validUntil",LocalDate.now().plusDays(30).toString(),"vatRate",0,"shippingFee",0,
                "depositPercent",20,"items",List.of(Map.of("variantId",bundleId,"quantity",2,"discountRate",0))),201);
        String quotationId = quotation.path("quotationId").asText();
        call(post(quotes + "/" + quotationId + "/send"),null,200);
        call(post(quotes + "/" + quotationId + "/accept"),null,200);
        var order = call(post("/api/v1/sales/orders/from-quotation/" + quotationId),null,201);
        UUID orderId = UUID.fromString(order.path("orderId").asText());
        assertThat(order.path("totalAmount").decimalValue()).isEqualByComparingTo("4000000");
        assertThat(order.path("depositAmount").decimalValue()).isEqualByComparingTo("800000");
        assertThat(jdbc.queryForObject("SELECT coalesce(sum(held_qty),0) FROM stock_reservations WHERE source_id=?",
                BigDecimal.class,orderId)).isZero();

        var receipt = call(post("/api/v1/finance/orders/" + orderId + "/payments"),
                Map.of("idempotencyKey",UUID.randomUUID(),"amount",800000,"paymentMethod","BANK_TRANSFER"),200);
        identity(accountant,"ACCOUNTANT");
        call(post("/api/v1/finance/payment-verifications/" + receipt.path("transactionId").asText() + "/verify"),null,200);
        var lines = jdbc.queryForList("SELECT order_item_id FROM order_items WHERE order_id=?",orderId)
                .stream().map(row -> Map.of("orderItemId",row.get("order_item_id"),"quantity",2)).toList();
        if (explicitSynchronization) {
            identity(owner,"SHOP_OWNER");
            call(post("/api/v1/sales/orders/" + orderId + "/stock-reservations/synchronize"),
                    Map.of("requestId",UUID.randomUUID(),"warehouseCode","WH_MAIN","lines",lines),200);
        }
        assertThat(jdbc.queryForObject("SELECT coalesce(sum(held_qty),0) FROM stock_reservations WHERE source_id=?",
                BigDecimal.class,orderId)).isEqualByComparingTo("4");

        UUID invoiceId = jdbc.queryForObject("SELECT invoice_id FROM sales_invoices WHERE order_id=?",UUID.class,orderId);
        identity(owner,"SHOP_OWNER");
        call(post("/api/v1/sales/invoices/" + invoiceId + "/issue"),null,200);
        UUID deliveryId = UUID.randomUUID();
        identity(accountant,"ACCOUNTANT");
        call(post("/api/v1/fulfillment/sales-invoices/" + invoiceId + "/deliveries"),
                Map.of("deliveryId",deliveryId,"warehouseCode","WH_MAIN","recipientName","Workflow customer",
                        "recipientPhone","0999999999","deliveryAddress","Workflow test address",
                        "scheduledDate",OffsetDateTime.now().plusDays(1).toString(),"codAmount",0,"items",lines),200);
        call(post("/api/v1/fulfillment/deliveries/" + deliveryId + "/confirm-issue"),null,200);
        call(put("/api/v1/fulfillment/delivery-assignments"),Map.of("shipperId",shipper,"deliveryIds",List.of(deliveryId)),200);
        identity(shipper,"SHIPPER");
        call(post("/api/v1/fulfillment/deliveries/" + deliveryId + "/start"),null,200);
        // Exercise both event orders: payment first and delivery first.
        if (explicitSynchronization) payRemaining(orderId, owner, accountant);
        assertThat(jdbc.queryForObject("SELECT order_status FROM orders WHERE order_id=?",String.class,orderId))
                .isEqualTo("PROCESSING");
        identity(shipper,"SHIPPER");
        var image = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB),"png",image);
        when(photos.store(any(),eq("image/png"))).thenReturn(new DeliveryPhotoStorage.Stored("workflow-proof"));
        var completed = call(multipart("/api/v1/fulfillment/deliveries/" + deliveryId + "/complete")
                .file(new MockMultipartFile("photos","proof.png","image/png",image.toByteArray())),null,200);
        assertThat(completed.path("deliveryStatus").asText()).isEqualTo("DELIVERED");
        for (UUID variant : variants) {
            assertThat(jdbc.queryForObject("SELECT on_hand_qty FROM inventories WHERE variant_id=?",BigDecimal.class,variant))
                    .isEqualByComparingTo("8");
            assertThat(jdbc.queryForObject("SELECT reserved_qty FROM inventories WHERE variant_id=?",BigDecimal.class,variant)).isZero();
        }
        assertThat(jdbc.queryForObject("SELECT sum(consumed_qty) FROM stock_reservations WHERE source_id=?",BigDecimal.class,orderId))
                .isEqualByComparingTo("4");
        assertThat(jdbc.queryForObject("SELECT sum(amount) FROM transactions WHERE order_id=? AND transaction_type='RECEIPT' AND status='VERIFIED'",BigDecimal.class,orderId))
                .isEqualByComparingTo(explicitSynchronization ? "4000000" : "800000");
        assertThat(jdbc.queryForObject("SELECT payment_status FROM orders WHERE order_id=?",String.class,orderId))
                .isEqualTo(explicitSynchronization ? "PAID" : "PARTIALLY_PAID");
        assertThat(jdbc.queryForObject("SELECT order_status FROM orders WHERE order_id=?",String.class,orderId))
                .isEqualTo(explicitSynchronization ? "COMPLETED" : "PROCESSING");
        if (!explicitSynchronization) payRemaining(orderId, owner, accountant);
        assertThat(jdbc.queryForObject("SELECT order_status FROM orders WHERE order_id=?",String.class,orderId))
                .isEqualTo("COMPLETED");
    }

    private void payRemaining(UUID orderId, UUID owner, UUID accountant) throws Exception {
        identity(owner,"SHOP_OWNER");
        var receipt = call(post("/api/v1/finance/orders/" + orderId + "/payments"),
                Map.of("idempotencyKey",UUID.randomUUID(),"amount",3200000,"paymentMethod","BANK_TRANSFER"),200);
        // Pending money must not complete an order, even after successful delivery.
        assertThat(jdbc.queryForObject("SELECT order_status FROM orders WHERE order_id=?",String.class,orderId))
                .isEqualTo("PROCESSING");
        identity(accountant,"ACCOUNTANT");
        call(post("/api/v1/finance/payment-verifications/" + receipt.path("transactionId").asText() + "/verify"),null,200);
    }
}
