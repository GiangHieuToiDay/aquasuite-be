package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.inventory.request.CreateGoodsReceiptItemRequest;
import com.aquasuite.ims.dto.inventory.request.CreateGoodsReceiptRequest;
import com.aquasuite.ims.dto.inventory.response.GoodsReceiptResponse;
import com.aquasuite.ims.dto.purchasing.request.ApplyQuotationToPoRequest;
import com.aquasuite.ims.dto.purchasing.request.CreatePoFromQuotationRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.response.ApplyQuotationResultResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.dto.purchasing.response.ReceivableItemView;
import com.aquasuite.ims.dto.purchasing.response.ReceivablePurchaseOrderView;
import com.aquasuite.ims.entity.inventory.GoodsReceipt;
import com.aquasuite.ims.entity.inventory.GoodsReceiptItem;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.inventory.SupplierProduct;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.PoPriceSource;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.repository.inventory.GoodsReceiptItemRepository;
import com.aquasuite.ims.repository.inventory.GoodsReceiptRepository;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.StockMovementRepository;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.inventory.impl.GoodsReceiptServiceImpl;
import com.aquasuite.ims.service.purchasing.helper.PoCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderPdfService;
import com.aquasuite.ims.service.purchasing.helper.QuotationPriceResolver;
import com.aquasuite.ims.service.purchasing.impl.PurchaseOrderServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PoFromQuotationServiceTest {

    @Mock private PurchaseOrderRepository purchaseOrderRepository;
    @Mock private PurchaseOrderItemRepository purchaseOrderItemRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private SupplierProductRepository supplierProductRepository;
    @Mock private CatalogLookupService catalogApi;
    @Mock private InventoryService inventoryApi;
    @Mock private IamQueryService iamApi;
    @Mock private PoCodeGenerator poCodeGenerator;
    @Mock private SupplierQuotationRepository supplierQuotationRepository;
    @Mock private QuotationRequestRepository quotationRequestRepository;
    @Mock private QuotationRequestService rfqService;

    private PurchaseOrderServiceImpl poService;
    private PurchaseOrderCalculator calculator;

    private UUID supplierId;
    private UUID variantId1;
    private UUID variantId2;
    private UUID quotationId;
    private UUID rfqId;
    private UUID userId;
    private Supplier activeSupplier;
    private CatalogSkuSummaryDto sku1;
    private CatalogSkuSummaryDto sku2;

    @BeforeEach
    void setUp() {
        calculator = new PurchaseOrderCalculator();
        poService = new PurchaseOrderServiceImpl(
                purchaseOrderRepository,
                purchaseOrderItemRepository,
                supplierRepository,
                supplierProductRepository,
                catalogApi,
                inventoryApi,
                iamApi,
                poCodeGenerator,
                calculator,
                new PurchaseOrderPdfService(),
                supplierQuotationRepository,
                quotationRequestRepository,
                rfqService,
                new QuotationPriceResolver()
        );

        supplierId = UUID.randomUUID();
        variantId1 = UUID.randomUUID();
        variantId2 = UUID.randomUUID();
        quotationId = UUID.randomUUID();
        rfqId = UUID.randomUUID();
        userId = UUID.randomUUID();

        activeSupplier = Supplier.builder()
                .supplierId(supplierId).supplierCode("SUP-01").supplierName("Inax").status(SupplierStatus.ACTIVE).build();
        sku1 = CatalogSkuSummaryDto.builder()
                .variantId(variantId1).productId(UUID.randomUUID()).sku("SKU-1").productName("Vòi 1").unit("cái").status("ACTIVE").build();
        sku2 = CatalogSkuSummaryDto.builder()
                .variantId(variantId2).productId(UUID.randomUUID()).sku("SKU-2").productName("Vòi 2").unit("cái").status("ACTIVE").build();

        lenient().when(iamApi.getCurrentUserId()).thenReturn(userId);
        lenient().when(iamApi.getUserById(userId)).thenReturn(UserSummaryDto.builder().id(userId).fullName("Accountant").build());
        lenient().when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        lenient().when(poCodeGenerator.generatePoCode()).thenReturn("PO-202612-0001");
        lenient().when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Tạo PO từ báo giá ACCEPTED (hỗ trợ partial apply + skippedItems) và giữ 4 số lẻ unitCost")
    void createDraftFromQuotationAppliesMatchedAndReportsSkipped() {
        SupplierQuotation sq = SupplierQuotation.builder()
                .supplierQuotationId(quotationId)
                .quotationCode("SQ-202612-0001")
                .supplierId(supplierId)
                .rfqId(rfqId)
                .status(SupplierQuotationStatus.ACCEPTED)
                .quotationDate(LocalDate.now())
                .validUntil(LocalDate.now().plusDays(15))
                .currency("VND")
                .priceIncludesVat(true)
                .vatRate(BigDecimal.TEN)
                .build();
        UUID sqItem1Id = UUID.randomUUID();
        sq.addItem(SupplierQuotationItem.builder()
                .supplierQuotationItemId(sqItem1Id)
                .variantId(variantId1)
                .supplierItemName("Vòi 1")
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .minQty(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000")) // /1.1 = 909090.9091
                .build());

        when(supplierQuotationRepository.findById(quotationId)).thenReturn(Optional.of(sq));
        when(purchaseOrderRepository.existsBySupplierQuotationIdAndStatusNot(quotationId, PurchaseOrderStatus.CANCELLED))
                .thenReturn(false);
        when(catalogApi.getSkuSummaries(List.of(variantId1, variantId2)))
                .thenReturn(Map.of(variantId1, sku1, variantId2, sku2));

        ApplyQuotationResultResponse result = poService.createDraftFromQuotation(
                CreatePoFromQuotationRequest.builder()
                        .supplierQuotationId(quotationId)
                        .items(List.of(
                                CreatePoFromQuotationRequest.PoQuotationLineRequest.builder()
                                        .variantId(variantId1).quantity(BigDecimal.valueOf(3)).build(),
                                CreatePoFromQuotationRequest.PoQuotationLineRequest.builder()
                                        .variantId(variantId2).quantity(BigDecimal.valueOf(2)).build()
                        ))
                        .build());

        assertThat(result.appliedItems()).hasSize(1);
        assertThat(result.skippedItems()).hasSize(1);
        assertEquals(variantId2, result.skippedItems().get(0).variantId());

        PurchaseOrderResponse po = result.purchaseOrder();
        assertEquals(quotationId, po.getSupplierQuotationId());
        assertEquals(new BigDecimal("909090.9091"), po.getItems().get(0).getUnitCost());
        assertEquals(PoPriceSource.QUOTATION, po.getItems().get(0).getPriceSource());
        // 3 * 909090.9091 = 2727272.7273 -> round2 HALF_UP = 2727272.73
        assertEquals(new BigDecimal("2727272.73"), po.getTotalAmount());
    }

    @Test
    @DisplayName("Sửa giá thủ công trên PO nháp reset priceSource = MANUAL; Confirm chặn báo giá hết hạn và đóng RFQ nếu hợp lệ")
    void manualEditResetsPriceSourceAndConfirmRevalidatesAndClosesRfq() {
        UUID poId = UUID.randomUUID();
        UUID sqItemId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .poCode("PO-202612-0002")
                .supplierId(supplierId)
                .supplierQuotationId(quotationId)
                .status(PurchaseOrderStatus.DRAFT)
                .version(0)
                .build();
        po.addItem(PurchaseOrderItem.builder()
                .purchaseOrderItemId(UUID.randomUUID())
                .variantId(variantId1)
                .sku("SKU-1")
                .productName("Vòi 1")
                .unit("cái")
                .quantityOrdered(BigDecimal.valueOf(3))
                .unitCost(new BigDecimal("909090.9091"))
                .lineTotal(new BigDecimal("2727272.73"))
                .sourceQuotationItemId(sqItemId)
                .priceSource(PoPriceSource.QUOTATION)
                .build());

        // 1) Manual edit changes unitCost -> resets priceSource to MANUAL
        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(po));
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, sku1));
        PurchaseOrderResponse edited = poService.updateDraft(poId, UpdatePurchaseOrderRequest.builder()
                .version(0)
                .items(List.of(UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest.builder()
                        .variantId(variantId1)
                        .quantity(BigDecimal.valueOf(3))
                        .unitCost(new BigDecimal("900000.0000"))
                        .build()))
                .build());
        assertEquals(PoPriceSource.MANUAL, edited.getItems().get(0).getPriceSource());
        assertNull(edited.getItems().get(0).getSourceQuotationItemId());

        // 2) Confirm fails if linked quotation became expired
        SupplierQuotation expiredSq = SupplierQuotation.builder()
                .supplierQuotationId(quotationId)
                .rfqId(rfqId)
                .status(SupplierQuotationStatus.ACCEPTED)
                .validUntil(LocalDate.now().minusDays(1))
                .build();
        when(supplierQuotationRepository.findById(quotationId)).thenReturn(Optional.of(expiredSq));
        AppException expiredEx = assertThrows(AppException.class, () -> poService.confirmPurchaseOrder(poId));
        assertEquals(PurchasingErrorCode.PO_QUOTATION_NO_LONGER_VALID.getCode(), expiredEx.getErrorCode().getCode());

        // 3) Confirm succeeds when valid -> closes linked RFQ
        expiredSq.setValidUntil(LocalDate.now().plusDays(5));
        when(supplierProductRepository.findByIdSupplierIdAndIdProductId(any(), any())).thenReturn(Optional.empty());
        when(supplierProductRepository.save(any(SupplierProduct.class))).thenAnswer(inv -> inv.getArgument(0));
        poService.confirmPurchaseOrder(poId);
        verify(rfqService).closeWhenPoConfirmed(rfqId);
    }

    @Test
    @DisplayName("GoodsReceiptServiceImpl và PurchaseOrderCalculator làm tròn HALF_UP 2 chữ số thập phân giống nhau")
    void goodsReceiptAndPurchaseOrderRoundingMatchIdentically() {
        BigDecimal unitCost = new BigDecimal("909090.9091");
        BigDecimal qty = new BigDecimal("3");
        BigDecimal poLineTotal = calculator.calculateLineTotal(qty, unitCost); // 2727272.73

        PurchaseOrderService purchasingApi = mock(PurchaseOrderService.class);
        GoodsReceiptRepository receiptRepo = mock(GoodsReceiptRepository.class);
        GoodsReceiptItemRepository receiptItemRepo = mock(GoodsReceiptItemRepository.class);
        InventoryRepository inventoryRepo = mock(InventoryRepository.class);
        StockMovementRepository movementRepo = mock(StockMovementRepository.class);
        IamQueryService grnIam = mock(IamQueryService.class);

        GoodsReceiptServiceImpl grnService = new GoodsReceiptServiceImpl(
                receiptRepo, receiptItemRepo, inventoryRepo, movementRepo, purchasingApi, grnIam);

        UUID poId = UUID.randomUUID();
        UUID poItemId = UUID.randomUUID();
        when(purchasingApi.lockReceivablePurchaseOrder(poId)).thenReturn(Optional.of(
                new ReceivablePurchaseOrderView(poId, "PO-1", "CONFIRMED", true, "WH_MAIN",
                        UUID.randomUUID(),
                        List.of(new ReceivableItemView(poItemId, variantId1, "SKU-1", "Vòi 1", "cái",
                                unitCost, qty, BigDecimal.ZERO, qty)))
        ));
        when(purchasingApi.applyGoodsReceipt(any(), any())).thenReturn("COMPLETED");
        when(receiptRepo.lockIdempotencyKey(any())).thenReturn(1);
        when(receiptRepo.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(receiptRepo.save(any(GoodsReceipt.class))).thenAnswer(inv -> {
            GoodsReceipt g = inv.getArgument(0);
            if (g.getGoodsReceiptId() == null) {
                g.setGoodsReceiptId(UUID.randomUUID());
            }
            return g;
        });
        when(receiptItemRepo.save(any(GoodsReceiptItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inventoryRepo.insertEmptyIfAbsent(any(), any(), any())).thenReturn(1);
        when(inventoryRepo.findByVariantIdAndWarehouseCodeForUpdate(variantId1, "WH_MAIN"))
                .thenReturn(Optional.of(Inventory.builder()
                        .inventoryId(UUID.randomUUID()).variantId(variantId1).warehouseCode("WH_MAIN")
                        .onHandQty(BigDecimal.ZERO).reservedQty(BigDecimal.ZERO).minimumQty(BigDecimal.ZERO).build()));
        when(inventoryRepo.save(any(Inventory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(movementRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GoodsReceiptResponse grn = grnService.createAndConfirm(CreateGoodsReceiptRequest.builder()
                .idempotencyKey(UUID.randomUUID())
                .purchaseOrderId(poId)
                .note("INV-01")
                .items(List.of(CreateGoodsReceiptItemRequest.builder()
                        .purchaseOrderItemId(poItemId)
                        .quantity(qty)
                        .build()))
                .build(), userId);

        assertEquals(poLineTotal, grn.totalAmount());
        assertEquals(poLineTotal, grn.items().get(0).lineTotal());
    }
}
