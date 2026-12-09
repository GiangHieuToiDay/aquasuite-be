package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderPdfService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchaseOrderPdfServiceTest {

    private final PurchaseOrderPdfService pdfService = new PurchaseOrderPdfService();

    @Test
    void generatePdf_confirmedOrderWithVietnameseContent_returnsValidPdf() {
        PurchaseOrderResponse po = PurchaseOrderResponse.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-20261209-001")
                .supplierName("Công ty TNHH Thiết bị vệ sinh TOTO Việt Nam")
                .supplierCode("SUP-TOTO")
                .supplierPhone("02438889999")
                .supplierAddress("KCN Thăng Long, Đông Anh, Hà Nội")
                .supplierTaxCode("0101234567")
                .warehouseCode("WH_MAIN")
                .status(PurchaseOrderStatus.CONFIRMED)
                .orderDate(LocalDate.of(2026, 12, 9))
                .expectedDate(LocalDate.of(2026, 12, 15))
                .totalAmount(new BigDecimal("15000000"))
                .note("Giao hàng trong giờ hành chính")
                .createdByName("Nguyễn Văn A")
                .items(List.of(
                        PurchaseOrderItemResponse.builder()
                                .sku("TOTO-MS885DT8")
                                .productName("Bồn cầu 1 khối TOTO MS885DT8")
                                .unit("Bộ")
                                .quantity(new BigDecimal("2"))
                                .unitCost(new BigDecimal("7500000"))
                                .lineTotal(new BigDecimal("15000000"))
                                .build()))
                .build();

        byte[] pdfBytes = pdfService.generatePdf(po);

        assertNotNull(pdfBytes);
        assertTrue(pdfBytes.length > 1000, "Generated PDF should be non-empty");
        String header = new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII);
        assertTrue(header.startsWith("%PDF-"), "Output should start with %PDF- header");
    }

    @Test
    void generatePdf_draftOrderWithEmptyOptionalFields_returnsValidPdf() {
        PurchaseOrderResponse po = PurchaseOrderResponse.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-DRAFT-001")
                .supplierName("Nhà cung cấp INAX")
                .status(PurchaseOrderStatus.DRAFT)
                .totalAmount(BigDecimal.ZERO)
                .items(List.of())
                .build();

        byte[] pdfBytes = pdfService.generatePdf(po);

        assertNotNull(pdfBytes);
        assertTrue(pdfBytes.length > 500);
        String header = new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII);
        assertTrue(header.startsWith("%PDF-"));
    }
}
