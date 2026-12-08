package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateRfqRequest;
import com.aquasuite.ims.dto.purchasing.request.MarkRfqSentRequest;
import com.aquasuite.ims.dto.purchasing.request.ReplenishmentCandidateFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateRfqRequest;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.dto.purchasing.response.RfqResponse;
import com.aquasuite.ims.dto.purchasing.response.VariantRfqSummaryView;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.inventory.SupplierProduct;
import com.aquasuite.ims.entity.inventory.SupplierProductId;
import com.aquasuite.ims.entity.purchasing.QuotationRequest;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.RfqStatus;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.RfqCodeGenerator;
import com.aquasuite.ims.service.purchasing.impl.QuotationRequestServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QuotationRequestServiceTest {

    @Mock private QuotationRequestRepository rfqRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private SupplierProductRepository supplierProductRepository;
    @Mock private CatalogLookupService catalogApi;
    @Mock private InventoryService inventoryApi;
    @Mock private PurchaseOrderTrackingQueryService trackingQueryService;
    @Mock private IamQueryService iamApi;
    @Mock private RfqCodeGenerator rfqCodeGenerator;

    private QuotationRequestServiceImpl service;

    private UUID supplierId;
    private UUID categoryId;
    private UUID productId1;
    private UUID productId2;
    private UUID variantId1;
    private UUID variantId2;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new QuotationRequestServiceImpl(
                rfqRepository,
                supplierRepository,
                supplierProductRepository,
                catalogApi,
                inventoryApi,
                trackingQueryService,
                iamApi,
                rfqCodeGenerator,
                new PurchaseOrderCalculator()
        );

        supplierId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        productId1 = UUID.randomUUID();
        productId2 = UUID.randomUUID();
        variantId1 = UUID.randomUUID();
        variantId2 = UUID.randomUUID();
        userId = UUID.randomUUID();

        lenient().when(iamApi.getCurrentUserId()).thenReturn(userId);
        lenient().when(iamApi.getUserById(userId)).thenReturn(
                UserSummaryDto.builder().id(userId).fullName("Nhân viên Kho").build()
        );
    }

    @Test
    @DisplayName("Lọc ứng viên hàng loạt theo NCC + Loại SP + Ngưỡng BELOW_QTY và cảnh báo SKU đang có RFQ mở")
    void replenishmentCandidatesFilterBySupplierCategoryThresholdAndOpenRfq() {
        CatalogSkuSummaryDto sku1 = CatalogSkuSummaryDto.builder()
                .variantId(variantId1).productId(productId1).sku("SKU-V01")
                .variantName("Vòi lavabo A").productName("Vòi lavabo").unit("chiếc").status("ACTIVE").build();
        CatalogSkuSummaryDto sku2 = CatalogSkuSummaryDto.builder()
                .variantId(variantId2).productId(productId2).sku("SKU-B02")
                .variantName("Bồn cầu B").productName("Bồn cầu").unit("chiếc").status("ACTIVE").build();

        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(List.of(
                SupplierProduct.builder().id(new SupplierProductId(supplierId, productId1)).build(),
                SupplierProduct.builder().id(new SupplierProductId(supplierId, productId2)).build()
        ));
        when(catalogApi.getAllActiveSkus()).thenReturn(List.of(sku1, sku2));
        when(catalogApi.getProductCategoryIds(any())).thenReturn(Map.of(
                productId1, categoryId,
                productId2, UUID.randomUUID()
        ));
        when(catalogApi.getActiveCategories()).thenReturn(List.of(
                CatalogCategorySummaryDto.builder().categoryId(categoryId).categoryName("Vòi rửa").status("ACTIVE").build()
        ));
        when(inventoryApi.getStockSummaries(List.of(variantId1))).thenReturn(Map.of(
                variantId1, new StockSummaryDto(UUID.randomUUID(), variantId1, "WH_MAIN",
                        BigDecimal.valueOf(4), BigDecimal.ZERO, BigDecimal.valueOf(4), BigDecimal.TEN, BigDecimal.valueOf(20), true)
        ));
        when(trackingQueryService.findLinesByVariantIds(List.of(variantId1), false)).thenReturn(List.of());
        when(trackingQueryService.findOpenRfqSummariesByVariantIds(List.of(variantId1))).thenReturn(Map.of(
                variantId1, VariantRfqSummaryView.builder()
                        .variantId(variantId1).openRfqCount(1).pendingRfqQty(BigDecimal.TEN).rfqState("WAITING_QUOTE").build()
        ));

        PageResponse<ReplenishmentCandidateResponse> page = service.getReplenishmentCandidates(
                ReplenishmentCandidateFilterRequest.builder()
                        .supplierId(supplierId)
                        .categoryId(categoryId)
                        .stockCondition(StockConditionFilter.BELOW_QTY)
                        .thresholdQty(BigDecimal.TEN)
                        .build());

        assertThat(page.getItems()).hasSize(1);
        ReplenishmentCandidateResponse item = page.getItems().get(0);
        assertEquals(variantId1, item.variantId());
        assertEquals(1, item.openRfqCount());
        assertEquals("WAITING_QUOTE", item.rfqState());
        assertEquals(0, BigDecimal.valueOf(16).compareTo(item.suggestedQty()));
    }

    @Test
    @DisplayName("Tạo RFQ sinh text Zalo chuẩn và hỗ trợ markSent + optimistic lock update")
    void createAndUpdateAndMarkSentRfqSuccess() {
        Supplier supplier = Supplier.builder()
                .supplierId(supplierId).supplierCode("SUP-01").supplierName("Inax VN").status(SupplierStatus.ACTIVE).build();
        CatalogSkuSummaryDto sku = CatalogSkuSummaryDto.builder()
                .variantId(variantId1).productId(productId1).sku("INAX-01")
                .variantName("Vòi Inax").productName("Vòi lavabo").unit("chiếc").status("ACTIVE").build();

        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(supplier));
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, sku));
        when(rfqCodeGenerator.generateRfqCode()).thenReturn("RFQ-202612-0001");
        when(rfqRepository.save(any(QuotationRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        RfqResponse created = service.createRfq(CreateRfqRequest.builder()
                .supplierId(supplierId)
                .items(List.of(CreateRfqRequest.RfqItemInput.builder()
                        .variantId(variantId1).quantity(BigDecimal.TEN).build()))
                .build());

        assertEquals("RFQ-202612-0001", created.rfqCode());
        assertEquals(RfqStatus.DRAFT, created.status());
        assertThat(created.messageText()).contains("Thám Vân Home", "Vòi lavabo (SKU: INAX-01): 10 chiếc");

        QuotationRequest entity = QuotationRequest.builder()
                .rfqId(created.rfqId()).rfqCode(created.rfqCode()).supplierId(supplierId)
                .status(RfqStatus.DRAFT).version(0).createdBy(userId).messageText(created.messageText())
                .build();
        when(rfqRepository.findById(created.rfqId())).thenReturn(Optional.of(entity));

        RfqResponse sent = service.markSent(created.rfqId(), MarkRfqSentRequest.builder().version(0).build());
        assertEquals(RfqStatus.SENT, sent.status());
        assertNotNull(sent.sentAt());

        AppException ex = assertThrows(AppException.class, () ->
                service.updateRfq(created.rfqId(), UpdateRfqRequest.builder()
                        .version(0)
                        .items(List.of(CreateRfqRequest.RfqItemInput.builder()
                                .variantId(variantId1).quantity(BigDecimal.valueOf(5)).build()))
                        .build()));
        assertEquals(PurchasingErrorCode.RFQ_NOT_DRAFT.getCode(), ex.getErrorCode().getCode());
    }
}
