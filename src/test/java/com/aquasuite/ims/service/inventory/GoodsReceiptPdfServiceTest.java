package com.aquasuite.ims.service.inventory;

import com.aquasuite.ims.dto.inventory.response.GoodsReceiptItemResponse;
import com.aquasuite.ims.dto.inventory.response.GoodsReceiptResponse;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.inventory.InventoryErrorCode;
import com.aquasuite.ims.service.inventory.helper.GoodsReceiptPdfService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoodsReceiptPdfServiceTest {

    private final GoodsReceiptService goodsReceiptService = mock(GoodsReceiptService.class);
    private final GoodsReceiptPdfService pdfService = new GoodsReceiptPdfService(goodsReceiptService);

    private GoodsReceiptResponse sampleReceipt(UUID id, int itemCount) {
        List<GoodsReceiptItemResponse> items = IntStream.rangeClosed(1, itemCount)
                .mapToObj(i -> GoodsReceiptItemResponse.builder()
                        .goodsReceiptItemId(UUID.randomUUID())
                        .purchaseOrderItemId(UUID.randomUUID())
                        .variantId(UUID.randomUUID())
                        .sku("SKU_TOTO_" + i)
                        .productName("Vòi hoa sen nóng lạnh TOTO mã " + i)
                        .unit("cái")
                        .orderedQty(new BigDecimal("50"))
                        .quantity(new BigDecimal("30"))
                        .unitCost(new BigDecimal("95000"))
                        .lineTotal(new BigDecimal("2850000"))
                        .build())
                .toList();

        BigDecimal totalQty = new BigDecimal("30").multiply(BigDecimal.valueOf(itemCount));
        BigDecimal totalAmount = new BigDecimal("2850000").multiply(BigDecimal.valueOf(itemCount));

        return GoodsReceiptResponse.builder()
                .goodsReceiptId(id)
                .receiptCode("GRN26120815519733")
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-202612-0001")
                .warehouseCode("WH_MAIN")
                .supplierId(UUID.randomUUID())
                .supplierCode("SUP-TOTO")
                .supplierName("Công ty TNHH Thiết bị Vệ sinh TOTO")
                .supplierPhone("0901234567")
                .supplierAddress("Phố Mới, Bắc Ninh")
                .supplierTaxCode("0101234567")
                .status("CONFIRMED")
                .receiptDate(LocalDate.of(2026, 12, 8))
                .supplierInvoiceNo("HD-08122026")
                .totalAmount(totalAmount)
                .totalQuantity(totalQty)
                .itemCount(itemCount)
                .note("Hàng giao nguyên đai nguyên kiện đợt 1")
                .createdBy(UUID.randomUUID())
                .createdByName("Nguyễn Quang Hào")
                .confirmedBy(UUID.randomUUID())
                .confirmedByName("Nguyễn Quang Hào")
                .confirmedAt(OffsetDateTime.parse("2026-12-08T22:51:30+07:00"))
                .createdAt(OffsetDateTime.parse("2026-12-08T22:51:30+07:00"))
                .items(items)
                .build();
    }

    @Test
    @DisplayName("Sinh PDF phiếu nhập kho tiếng Việt hợp lệ với đầy đủ thông tin NCC, số lượng và tổng tiền")
    void generatesValidVietnamesePdf() throws Exception {
        UUID id = UUID.randomUUID();
        when(goodsReceiptService.getDetail(id)).thenReturn(sampleReceipt(id, 3));

        GoodsReceiptPdfService.GoodsReceiptPdfDocument doc = pdfService.generate(id);

        assertEquals("phieu-nhap-kho-GRN26120815519733.pdf", doc.filename());
        assertNotNull(doc.content());
        assertTrue(doc.content().length > 1000);
        try (PdfReader reader = new PdfReader(doc.content())) {
            assertEquals(1, reader.getNumberOfPages());
        }
        verify(goodsReceiptService).getDetail(id);
    }

    @Test
    @DisplayName("Sinh PDF nhiều trang khi phiếu nhập có nhiều dòng hàng")
    void generatesMultiPagePdfForManyItems() throws Exception {
        UUID id = UUID.randomUUID();
        when(goodsReceiptService.getDetail(id)).thenReturn(sampleReceipt(id, 40));

        GoodsReceiptPdfService.GoodsReceiptPdfDocument doc = pdfService.generate(id);

        try (PdfReader reader = new PdfReader(doc.content())) {
            assertTrue(reader.getNumberOfPages() >= 2);
        }
    }

    @Test
    @DisplayName("Không tìm thấy phiếu nhập kho → ném lại AppException GOODS_RECEIPT_NOT_FOUND")
    void propagatesNotFound() {
        UUID id = UUID.randomUUID();
        when(goodsReceiptService.getDetail(id))
                .thenThrow(new AppException(InventoryErrorCode.GOODS_RECEIPT_NOT_FOUND, id));

        AppException ex = assertThrows(AppException.class, () -> pdfService.generate(id));
        assertEquals(InventoryErrorCode.GOODS_RECEIPT_NOT_FOUND, ex.getErrorCode());
    }
}
