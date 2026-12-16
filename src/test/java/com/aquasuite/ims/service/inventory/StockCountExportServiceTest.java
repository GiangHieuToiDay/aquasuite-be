package com.aquasuite.ims.service.inventory;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.inventory.request.StockCountExportRequest;
import com.aquasuite.ims.dto.inventory.response.StockCountItemResponse;
import com.aquasuite.ims.dto.inventory.response.StockCountResponse;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.enums.inventory.InventoryStockStatus;
import com.aquasuite.ims.enums.inventory.StockCountExportScope;
import com.aquasuite.ims.enums.inventory.StockCountStatus;
import com.aquasuite.ims.event.inventory.StockCountExportedEvent;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.impl.StockCountExportServiceImpl;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StockCountExportServiceTest {
    private final InventoryRepository inventories = mock(InventoryRepository.class);
    private final StockCountService stockCounts = mock(StockCountService.class);
    private final CatalogLookupService catalog = mock(CatalogLookupService.class);
    private final IamQueryService iam = mock(IamQueryService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final StockCountExportService service = new StockCountExportServiceImpl(inventories, stockCounts, catalog, iam, events);
    private final UUID actorId = UUID.randomUUID();
    private final UUID variantId = UUID.randomUUID();
    private final CatalogSkuSummaryDto sku = CatalogSkuSummaryDto.builder()
            .variantId(variantId).sku("BASIN-001").productName("Chậu rửa")
            .unit("cái").serialTracking(true).build();

    @Test
    void exportsAllMatchingPagesAndCountsZeroAsAnActualQuantity() throws Exception {
        var firstPage = PageRequest.of(0, 250, Sort.by("inventoryId"));
        var matching = Inventory.builder().variantId(variantId)
                .onHandQty(new BigDecimal("12")).reservedQty(new BigDecimal("2")).build();
        var unrelated = Inventory.builder().variantId(UUID.randomUUID()).build();
        when(iam.getUserById(actorId)).thenReturn(UserSummaryDto.builder()
                .id(actorId).fullName("Nguyễn Văn An").username("stock-counter").build());
        when(catalog.getAllActiveSkus()).thenReturn(List.of(sku));
        when(inventories.findByWarehouseCode("WH_MAIN", firstPage))
                .thenReturn(new SliceImpl<>(List.of(unrelated), firstPage, true));
        when(inventories.findByWarehouseCode("WH_MAIN", firstPage.next()))
                .thenReturn(new SliceImpl<>(List.of(matching), firstPage.next(), false));

        var result = service.export(new StockCountExportRequest(null, null, "basin",
                InventoryStockStatus.IN_STOCK, false, null, false), actorId);

        assertThat(result.filename()).startsWith("Phieu_Kiem_Ke_Kho_WH_MAIN_").endsWith(".xlsx");
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(result.content()))) {
            var sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Thời điểm xuất");
            assertThat(sheet.getRow(1).getCell(2).getStringCellValue())
                    .matches("\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2} \\(GMT\\+7\\)");
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("Người xuất");
            assertThat(sheet.getRow(2).getCell(2).getStringCellValue()).isEqualTo("Nguyễn Văn An");
            assertThat(sheet.getRow(3).getCell(2).getStringCellValue()).isEqualTo("Danh sách tồn kho theo bộ lọc hiện tại");
            var row = sheet.getRow(9);
            assertThat(sheet.getLastRowNum()).isEqualTo(9);
            assertThat(row.getCell(1).getStringCellValue()).isEqualTo("BASIN-001");
            assertThat(row.getCell(6).getNumericCellValue()).isEqualTo(12);
            assertThat(row.getCell(7).getNumericCellValue()).isEqualTo(2);
            assertThat(row.getCell(8).getCellType()).isEqualTo(CellType.BLANK);
            var evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            assertThat(evaluator.evaluate(row.getCell(9)).getStringValue()).isEmpty();
            row.getCell(8).setCellValue(0);
            evaluator.notifyUpdateCell(row.getCell(8));
            assertThat(evaluator.evaluate(row.getCell(9)).getNumberValue()).isEqualTo(-12);
        }
        verify(events).publishEvent(any(StockCountExportedEvent.class));
    }

    @Test
    void blindSlipPreservesSkuDetailsButLeavesOutNotesBalancesAndFormulas() throws Exception {
        UUID slipId = UUID.randomUUID();
        when(iam.getUserById(actorId)).thenReturn(UserSummaryDto.builder()
                .id(actorId).fullName(" ").username("stock-counter").build());
        when(catalog.getSkuSummaries(List.of(variantId))).thenReturn(Map.of(variantId, sku));
        when(stockCounts.getStockCountDetail(slipId)).thenReturn(StockCountResponse.builder()
                .stockCountCode("STC-01").warehouseCode("WH_MAIN").status(StockCountStatus.PENDING_APPROVAL)
                .note("System balance 876543.21")
                .items(List.of(StockCountItemResponse.builder().variantId(variantId)
                        .systemQty(new BigDecimal("876543.21")).actualQty(new BigDecimal("47"))
                        .reason("Old reason").build())).build());

        var result = service.export(new StockCountExportRequest(StockCountExportScope.STOCK_COUNT,
                null, null, null, false, slipId, true), actorId);

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(result.content()))) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(1);
            var sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(2).getCell(2).getStringCellValue()).isEqualTo("stock-counter");
            assertThat(sheet.getRow(3).getCell(2).getStringCellValue()).isEqualTo("Danh sách hàng theo phiếu kiểm kê");
            assertThat(sheet.getRow(5).getCell(2).getStringCellValue()).isEqualTo("STC-01");
            assertThat((Object) sheet.getRow(6)).isNull();
            assertThat(sheet.getRow(8).getLastCellNum()).isEqualTo((short) 8);
            assertThat(sheet.getRow(8).getCell(6).getStringCellValue()).isEqualTo("Tồn thực tế");
            assertThat(sheet.getRow(9).getCell(6).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(sheet.getRow(9).getCell(7).getCellType()).isEqualTo(CellType.BLANK);
            for (var row : sheet) {
                for (var cell : row) {
                    assertThat(cell.getCellType()).isNotEqualTo(CellType.FORMULA);
                    assertThat(cell.toString()).doesNotContain("876543", "Old reason");
                }
            }
        }
        verifyNoInteractions(inventories);
    }

    @Test
    void rejectsAnInvalidScopeBeforeReadingOrRecordingAudit() {
        assertThatThrownBy(() -> service.export(new StockCountExportRequest(
                StockCountExportScope.STOCK_COUNT, null, null, null, false, null, false), actorId))
                .isInstanceOf(AppException.class);
        verifyNoInteractions(inventories, stockCounts, catalog, events);
    }
}
