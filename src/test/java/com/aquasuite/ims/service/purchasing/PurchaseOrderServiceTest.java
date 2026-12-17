package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.inventory.SupplierProduct;
import com.aquasuite.ims.entity.inventory.SupplierProductId;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.service.purchasing.PurchaseOrderService;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.purchasing.request.*;
import com.aquasuite.ims.dto.purchasing.response.LowStockSuggestionResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierItemOptionResponse;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.service.purchasing.helper.PoCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderPdfService;
import com.aquasuite.ims.service.purchasing.impl.PurchaseOrderServiceImpl;
import com.aquasuite.ims.exception.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderServiceTest {

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;

    @Mock
    private PurchaseOrderItemRepository purchaseOrderItemRepository;

    @Mock
    private SupplierRepository supplierRepository;

    @Mock
    private SupplierProductRepository supplierProductRepository;

    @Mock
    private CatalogLookupService catalogApi;

    @Mock
    private InventoryService inventoryApi;

    @Mock
    private IamQueryService iamApi;

    @Mock
    private PoCodeGenerator poCodeGenerator;

    private PurchaseOrderCalculator calculator;
    private PurchaseOrderPdfService pdfService;
    private PurchaseOrderServiceImpl purchaseOrderService;

    private UUID supplierId;
    private UUID variantId1;
    private UUID variantId2;
    private UUID productId1;
    private UUID userId;

    private Supplier activeSupplier;
    private CatalogSkuSummaryDto skuDto1;
    private CatalogSkuSummaryDto skuDto2;

    @BeforeEach
    void setUp() {
        calculator = new PurchaseOrderCalculator();
        pdfService = new PurchaseOrderPdfService();
        purchaseOrderService = new PurchaseOrderServiceImpl(
                purchaseOrderRepository,
                purchaseOrderItemRepository,
                supplierRepository,
                supplierProductRepository,
                catalogApi,
                inventoryApi,
                iamApi,
                poCodeGenerator,
                calculator,
                pdfService, mock(com.aquasuite.ims.repository.audit.AuditLogRepository.class),
                new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules()
        );

        supplierId = UUID.randomUUID();
        variantId1 = UUID.randomUUID();
        variantId2 = UUID.randomUUID();
        productId1 = UUID.randomUUID();
        userId = UUID.randomUUID();

        activeSupplier = Supplier.builder()
                .supplierId(supplierId)
                .supplierCode("SUP-001")
                .supplierName("Inax LIXIL Vietnam")
                .phone("0912345678")
                .status(SupplierStatus.ACTIVE)
                .build();

        skuDto1 = CatalogSkuSummaryDto.builder()
                .variantId(variantId1)
                .productId(productId1)
                .sku("SKU-INAX-01")
                .variantName("Vòi lavabo Inax LFV-1112S")
                .productName("Vòi lavabo nóng lạnh")
                .unit("cái")
                .sellingPrice(new BigDecimal("1500000"))
                .costPrice(new BigDecimal("1000000"))
                .status("ACTIVE")
                .build();

        skuDto2 = CatalogSkuSummaryDto.builder()
                .variantId(variantId2)
                .productId(productId1)
                .sku("SKU-PIPE-MET")
                .variantName("Ống đồng dẫn nước")
                .productName("Ống đồng")
                .unit("mét")
                .sellingPrice(new BigDecimal("200000"))
                .costPrice(new BigDecimal("120000"))
                .status("ACTIVE")
                .build();

        lenient().when(iamApi.getCurrentUserId()).thenReturn(userId);
        lenient().when(iamApi.getUserById(userId)).thenReturn(
                UserSummaryDto.builder().id(userId).fullName("Shop Owner").build()
        );
    }

    @Test
    @DisplayName("Create Draft PO - Phase 1: Total amount is 0, unit cost is null, status is DRAFT")
    void testCreateDraft_Success() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        when(poCodeGenerator.generatePoCode()).thenReturn("PO-202611-0001");
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        CreatePurchaseOrderRequest request = CreatePurchaseOrderRequest.builder()
                .supplierId(supplierId)
                .warehouseCode("WH_MAIN")
                .items(List.of(
                        CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(new BigDecimal("10"))
                                .build()
                ))
                .build();

        PurchaseOrderResponse response = purchaseOrderService.createDraft(request);

        assertNotNull(response);
        assertEquals("PO-202611-0001", response.getPoCode());
        assertEquals(PurchaseOrderStatus.DRAFT, response.getStatus());
        assertEquals(BigDecimal.ZERO, response.getTotalAmount());
        assertEquals(1, response.getItems().size());

        var item = response.getItems().get(0);
        assertEquals(new BigDecimal("10"), item.getQuantity());
        assertNull(item.getUnitCost(), "Phase 1 create form must not have unit cost");
        assertNull(item.getLineTotal());
    }

    @Test
    @DisplayName("Create Draft PO - Supplier not active should throw SUPPLIER_NOT_ACTIVE")
    void testCreateDraft_SupplierNotActive_Throws() {
        Supplier inactiveSupplier = Supplier.builder()
                .supplierId(supplierId)
                .supplierName("Inactive NCC")
                .status(SupplierStatus.INACTIVE)
                .build();
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(inactiveSupplier));

        CreatePurchaseOrderRequest request = CreatePurchaseOrderRequest.builder()
                .supplierId(supplierId)
                .items(List.of(
                        CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(BigDecimal.TEN)
                                .build()
                ))
                .build();

        AppException ex = assertThrows(AppException.class, () -> purchaseOrderService.createDraft(request));
        assertEquals(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Create Draft PO - Duplicate SKU in request should throw DUPLICATE_SKU_IN_PO")
    void testCreateDraft_DuplicateSku_Throws() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));

        CreatePurchaseOrderRequest request = CreatePurchaseOrderRequest.builder()
                .supplierId(supplierId)
                .items(List.of(
                        CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(BigDecimal.ONE)
                                .build(),
                        CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(BigDecimal.TEN)
                                .build()
                ))
                .build();

        AppException ex = assertThrows(AppException.class, () -> purchaseOrderService.createDraft(request));
        assertEquals(PurchasingErrorCode.DUPLICATE_SKU_IN_PO.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Create Draft PO - Discrete unit with decimals should throw INVALID_QUANTITY")
    void testCreateDraft_InvalidQuantity_DiscreteUnit_Throws() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));

        CreatePurchaseOrderRequest request = CreatePurchaseOrderRequest.builder()
                .supplierId(supplierId)
                .items(List.of(
                        CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(new BigDecimal("10.5")) // 'cái' cannot have decimals
                                .build()
                ))
                .build();

        AppException ex = assertThrows(AppException.class, () -> purchaseOrderService.createDraft(request));
        assertEquals(PurchasingErrorCode.INVALID_QUANTITY.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Create Draft PO - Continuous unit (mét) allows up to 2 decimal places")
    void testCreateDraft_ValidQuantity_ContinuousUnit_Success() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(catalogApi.getSkuSummaries(List.of(variantId2))).thenReturn(Map.of(variantId2, skuDto2));
        when(poCodeGenerator.generatePoCode()).thenReturn("PO-202611-0002");
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        CreatePurchaseOrderRequest request = CreatePurchaseOrderRequest.builder()
                .supplierId(supplierId)
                .items(List.of(
                        CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest.builder()
                                .variantId(variantId2)
                                .quantity(new BigDecimal("15.75")) // 'mét' allows 2 decimals
                                .build()
                ))
                .build();

        PurchaseOrderResponse response = purchaseOrderService.createDraft(request);
        assertNotNull(response);
        assertEquals(new BigDecimal("15.75"), response.getItems().get(0).getQuantity());
    }

    @Test
    @DisplayName("Update Draft PO - Phase 2: Enter unit cost and expected date, calculate total amount")
    void testUpdateDraft_Success() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .poCode("PO-202611-0001")
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.DRAFT)
                .version(0)
                .orderDate(LocalDate.now())
                .totalAmount(BigDecimal.ZERO)
                .build();

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(po));
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdatePurchaseOrderRequest request = UpdatePurchaseOrderRequest.builder()
                .version(0)
                .expectedDate(LocalDate.now().plusDays(7))
                .note("Đã chốt giá qua Zalo, giao hàng trước 17h")
                .items(List.of(
                        UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(new BigDecimal("10"))
                                .unitCost(new BigDecimal("950000.00"))
                                .build()
                ))
                .build();

        PurchaseOrderResponse response = purchaseOrderService.updateDraft(poId, request);

        assertNotNull(response);
        assertEquals(new BigDecimal("9500000.00"), response.getTotalAmount());
        assertEquals("Đã chốt giá qua Zalo, giao hàng trước 17h", response.getNote());
        assertEquals(1, response.getItems().size());
        assertEquals(new BigDecimal("950000.00"), response.getItems().get(0).getUnitCost());
        assertEquals(new BigDecimal("9500000.00"), response.getItems().get(0).getLineTotal());
    }

    @Test
    @DisplayName("Update PO - Optimistic lock conflict throws PO_VERSION_CONFLICT")
    void testUpdateDraft_VersionConflict_Throws() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .status(PurchaseOrderStatus.DRAFT)
                .version(2)
                .build();

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(po));

        UpdatePurchaseOrderRequest request = UpdatePurchaseOrderRequest.builder()
                .version(1) // version mismatch
                .items(List.of(
                        UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(BigDecimal.ONE)
                                .build()
                ))
                .build();

        AppException ex = assertThrows(AppException.class, () -> purchaseOrderService.updateDraft(poId, request));
        assertEquals(PurchasingErrorCode.PO_VERSION_CONFLICT.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Update PO - Inactive supplier throws SUPPLIER_NOT_ACTIVE")
    void testUpdateDraft_InactiveSupplier_Throws() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.DRAFT)
                .version(0)
                .build();
        Supplier inactiveSupplier = Supplier.builder()
                .supplierId(supplierId)
                .supplierName("Inactive Supplier")
                .status(SupplierStatus.INACTIVE)
                .build();

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(po));
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(inactiveSupplier));

        UpdatePurchaseOrderRequest request = UpdatePurchaseOrderRequest.builder()
                .version(0)
                .items(List.of(
                        UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(BigDecimal.ONE)
                                .build()
                ))
                .build();

        AppException ex = assertThrows(AppException.class, () -> purchaseOrderService.updateDraft(poId, request));
        assertEquals(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Confirm PO - Phase 3: Transition DRAFT -> CONFIRMED, all items have prices")
    void testConfirm_Success() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .poCode("PO-202611-0001")
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.DRAFT)
                .build();

        PurchaseOrderItem item = PurchaseOrderItem.builder()
                .purchaseOrderItemId(UUID.randomUUID())
                .purchaseOrder(po)
                .variantId(variantId1)
                .sku("SKU-01")
                .quantityOrdered(new BigDecimal("10"))
                .unitCost(new BigDecimal("500000.00"))
                .build();
        po.addItem(item);

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(po));
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        PurchaseOrderResponse response = purchaseOrderService.confirmPurchaseOrder(poId, List.of(productId1));

        assertNotNull(response);
        assertEquals(PurchaseOrderStatus.CONFIRMED, response.getStatus());
        assertEquals(new BigDecimal("5000000.00"), response.getTotalAmount());
        assertEquals(userId, response.getConfirmedBy());
        assertNotNull(response.getConfirmedAt());
    }

    @Test
    @DisplayName("Confirm PO - Missing unit cost throws PO_CONFIRM_MISSING_PRICE")
    void testConfirm_MissingPrice_Throws() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.DRAFT)
                .build();

        PurchaseOrderItem item = PurchaseOrderItem.builder()
                .variantId(variantId1)
                .sku("SKU-01")
                .quantityOrdered(BigDecimal.TEN)
                .unitCost(null) // Missing price
                .build();
        po.addItem(item);

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(po));
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));

        AppException ex = assertThrows(AppException.class, () -> purchaseOrderService.confirmPurchaseOrder(poId, List.of(productId1)));
        assertEquals(PurchasingErrorCode.PO_CONFIRM_MISSING_PRICE.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Cancel PO - Confirmed with existing goods receipt throws PO_CANNOT_CANCEL_RECEIPT_EXISTS")
    void testCancel_Confirmed_ReceiptExists_Throws() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .status(PurchaseOrderStatus.CONFIRMED)
                .build();

        when(purchaseOrderRepository.findByIdForUpdate(poId)).thenReturn(Optional.of(po));
        when(inventoryApi.hasConfirmedGoodsReceipt(poId)).thenReturn(true);

        CancelPurchaseOrderRequest request = CancelPurchaseOrderRequest.builder()
                .cancelReason("Nhà cung cấp hủy giao hàng")
                .build();

        AppException ex = assertThrows(AppException.class, () -> purchaseOrderService.cancelPurchaseOrder(poId, request));
        assertEquals(PurchasingErrorCode.PO_CANNOT_CANCEL_RECEIPT_EXISTS.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Close PO - Status must be PARTIALLY_RECEIVED, closed with reason")
    void testClose_PartiallyReceived_Success() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.PARTIALLY_RECEIVED)
                .build();

        when(purchaseOrderRepository.findByIdForUpdate(poId)).thenReturn(Optional.of(po));
        when(inventoryApi.hasDraftGoodsReceipt(poId)).thenReturn(false);
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        ClosePurchaseOrderRequest request = ClosePurchaseOrderRequest.builder()
                .closeReason("Nhà cung cấp hết hàng đợt 2, đồng ý chốt nhận thiếu")
                .build();

        PurchaseOrderResponse response = purchaseOrderService.closePurchaseOrder(poId, request);

        assertEquals(PurchaseOrderStatus.COMPLETED, response.getStatus());
        assertEquals("Nhà cung cấp hết hàng đợt 2, đồng ý chốt nhận thiếu", response.getCloseReason());
        assertEquals(userId, response.getClosedBy());
    }

    @Test
    @DisplayName("Low-Stock Suggestions - Auto-Fill algorithm: maxStock - availableStock - incomingStock")
    void testGetLowStockSuggestions_Success() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));

        SupplierProduct sp = SupplierProduct.builder()
                .id(SupplierProductId.builder().supplierId(supplierId).productId(productId1).build())
                .lastSupplyPrice(new BigDecimal("900000.00"))
                .build();
        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(List.of(sp));
        when(catalogApi.getSkusByProductIds(List.of(productId1))).thenReturn(List.of(skuDto1));

        // Available = 5, Min = 10, Max = 30 -> Low stock!
        StockSummaryDto stock = StockSummaryDto.builder()
                .variantId(variantId1)
                .availableQty(new BigDecimal("5"))
                .minimumQty(new BigDecimal("10"))
                .maximumQty(new BigDecimal("30"))
                .onHandQty(new BigDecimal("5"))
                .build();
        when(inventoryApi.getStockSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, stock));
        // Incoming in open POs = 10
        PurchaseOrderItem openItem = PurchaseOrderItem.builder()
                .variantId(variantId1)
                .quantityOrdered(new BigDecimal("10"))
                .quantityReceived(BigDecimal.ZERO)
                .build();
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(eq(List.of(variantId1)), any()))
                .thenReturn(List.of(openItem));

        List<LowStockSuggestionResponse> suggestions = purchaseOrderService.getLowStockSuggestions(supplierId);

        assertEquals(1, suggestions.size());
        LowStockSuggestionResponse s = suggestions.get(0);
        assertEquals(variantId1, s.getVariantId());
        // Proposed = 30 (max) - 5 (avail) - 10 (incoming) = 15
        assertEquals(new BigDecimal("15"), s.getSuggestedQty());
        assertEquals(new BigDecimal("900000.00"), s.getLastSupplyPrice());
    }

    @Test
    @DisplayName("Low-Stock Suggestions - Without maximumQty falls back to minimumQty - available - incoming or 1 at boundary")
    void testGetLowStockSuggestions_NoMaxThreshold_FallsBackToMinimum() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));

        SupplierProduct sp = SupplierProduct.builder()
                .id(SupplierProductId.builder().supplierId(supplierId).productId(productId1).build())
                .lastSupplyPrice(new BigDecimal("500000.00"))
                .build();
        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(List.of(sp));
        when(catalogApi.getSkusByProductIds(List.of(productId1))).thenReturn(List.of(skuDto1, skuDto2));

        // variantId1: avail=4, min=10, max=null -> deficit 6
        // variantId2: avail=10, min=10, max=null -> boundary -> no deficit
        StockSummaryDto stock1 = StockSummaryDto.builder()
                .variantId(variantId1)
                .availableQty(new BigDecimal("4"))
                .minimumQty(new BigDecimal("10"))
                .maximumQty(null)
                .onHandQty(new BigDecimal("4"))
                .build();
        StockSummaryDto stock2 = StockSummaryDto.builder()
                .variantId(variantId2)
                .availableQty(new BigDecimal("10"))
                .minimumQty(new BigDecimal("10"))
                .maximumQty(null)
                .onHandQty(new BigDecimal("10"))
                .build();
        when(inventoryApi.getStockSummaries(List.of(variantId1, variantId2)))
                .thenReturn(Map.of(variantId1, stock1, variantId2, stock2));
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(eq(List.of(variantId1, variantId2)), any()))
                .thenReturn(Collections.emptyList());

        List<LowStockSuggestionResponse> suggestions = purchaseOrderService.getLowStockSuggestions(supplierId);

        assertEquals(2, suggestions.size());
        assertEquals(new BigDecimal("6"), suggestions.get(0).getSuggestedQty());
        assertEquals(BigDecimal.ZERO, suggestions.get(1).getSuggestedQty());
    }

    @Test
    @DisplayName("Low-Stock Suggestions - Strictly scoped to supplier_products (returns empty if supplier has no mapped products)")
    void testGetLowStockSuggestions_EmptySupplierProducts_ReturnsEmptyStrictlyScopedToSupplier() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(Collections.emptyList());

        List<LowStockSuggestionResponse> suggestions = purchaseOrderService.getLowStockSuggestions(supplierId);

        assertTrue(suggestions.isEmpty());
        verify(catalogApi, never()).getAllActiveSkus();
        verify(catalogApi, never()).getSkusByProductIds(any());
    }

    @Test
    @DisplayName("Confirm PO - Upserts supplier_products link and lastSupplyPrice")
    void testConfirm_UpsertsSupplierProductLink() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .poCode("PO-202611-0099")
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.DRAFT)
                .build();
        po.addItem(PurchaseOrderItem.builder()
                .purchaseOrderItemId(UUID.randomUUID())
                .variantId(variantId1)
                .sku("SKU-INAX-01")
                .quantityOrdered(new BigDecimal("5"))
                .unitCost(new BigDecimal("850000.00"))
                .build());

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(po));
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(supplierProductRepository.findByIdSupplierIdAndIdProductId(supplierId, productId1))
                .thenReturn(Optional.empty());

        var denied = assertThrows(AppException.class, () -> purchaseOrderService.confirmPurchaseOrder(poId, List.of()));
        assertEquals(PurchasingErrorCode.APPROVAL_REQUIRED, denied.getErrorCode());
        verify(supplierProductRepository, never()).save(any());
        purchaseOrderService.confirmPurchaseOrder(poId, List.of(productId1));

        ArgumentCaptor<SupplierProduct> captor = ArgumentCaptor.forClass(SupplierProduct.class);
        verify(supplierProductRepository).save(captor.capture());
        assertEquals(supplierId, captor.getValue().getId().getSupplierId());
        assertEquals(productId1, captor.getValue().getId().getProductId());
        assertEquals(new BigDecimal("850000.00"), captor.getValue().getLastSupplyPrice());
    }

    @Test
    @DisplayName("Restock Prefill - Single low-stock SKU with single active supplier auto-selects supplier and computes suggestedQty")
    void testGetRestockPrefill_SingleSku_SingleActiveSupplier() {
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        StockSummaryDto stock = StockSummaryDto.builder()
                .variantId(variantId1)
                .onHandQty(new BigDecimal("8"))
                .reservedQty(new BigDecimal("3"))
                .availableQty(new BigDecimal("5"))
                .minimumQty(new BigDecimal("10"))
                .maximumQty(new BigDecimal("30"))
                .build();
        when(inventoryApi.getStockSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, stock));

        PurchaseOrderItem openItem = PurchaseOrderItem.builder()
                .variantId(variantId1)
                .quantityOrdered(new BigDecimal("10"))
                .quantityReceived(BigDecimal.ZERO)
                .build();
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(eq(List.of(variantId1)), any()))
                .thenReturn(List.of(openItem));

        SupplierProduct sp = SupplierProduct.builder()
                .id(SupplierProductId.builder().supplierId(supplierId).productId(productId1).build())
                .lastSupplyPrice(new BigDecimal("900000.00"))
                .createdAt(Instant.parse("2026-11-01T10:00:00Z"))
                .build();
        when(supplierProductRepository.findByIdProductIdIn(anyCollection())).thenReturn(List.of(sp));
        when(supplierRepository.findAllById(Set.of(supplierId))).thenReturn(List.of(activeSupplier));

        PurchaseOrderRestockPrefillResponse response = purchaseOrderService.getRestockPrefill(List.of(variantId1, variantId1));

        assertEquals(supplierId, response.getPreferredSupplierId());
        assertEquals(1, response.getCandidateSuppliers().size());
        assertTrue(response.getCandidateSuppliers().get(0).isSuppliesAllSelected());
        assertEquals(1, response.getCandidateSuppliers().get(0).getMatchedSkuCount());

        assertEquals(1, response.getItems().size());
        PurchaseOrderRestockPrefillResponse.PrefillItem item = response.getItems().get(0);
        assertEquals(variantId1, item.getVariantId());
        assertEquals("SKU-INAX-01", item.getSku());
        assertEquals(new BigDecimal("15"), item.getSuggestedQty()); // 30 - 5 - 10
        assertFalse(item.isAlreadyCoveredByIncoming());
        assertEquals(new BigDecimal("900000.00"), item.getLastSupplyPrice());
        assertEquals(1, item.getSupplierOptions().size());
    }

    @Test
    @DisplayName("Restock Prefill - Out-of-stock SKU without threshold and without supplier still prefills SKU with suggestedQty=0")
    void testGetRestockPrefill_OutOfStock_NoThreshold_NoSupplier() {
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        StockSummaryDto stock = StockSummaryDto.builder()
                .variantId(variantId1)
                .onHandQty(BigDecimal.ZERO)
                .reservedQty(BigDecimal.ZERO)
                .availableQty(BigDecimal.ZERO)
                .minimumQty(BigDecimal.ZERO)
                .maximumQty(null)
                .build();
        when(inventoryApi.getStockSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, stock));
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(eq(List.of(variantId1)), any()))
                .thenReturn(Collections.emptyList());
        when(supplierProductRepository.findByIdProductIdIn(anyCollection())).thenReturn(Collections.emptyList());

        PurchaseOrderRestockPrefillResponse response = purchaseOrderService.getRestockPrefill(List.of(variantId1));

        assertNull(response.getPreferredSupplierId());
        assertTrue(response.getCandidateSuppliers().isEmpty());
        assertEquals(1, response.getItems().size());

        PurchaseOrderRestockPrefillResponse.PrefillItem item = response.getItems().get(0);
        assertEquals(variantId1, item.getVariantId());
        assertEquals(BigDecimal.ZERO, item.getSuggestedQty());
        assertFalse(item.isAlreadyCoveredByIncoming());
        assertNull(item.getLastSupplyPrice());
        assertTrue(item.getSupplierOptions().isEmpty());
    }

    @Test
    @DisplayName("Restock Prefill - Incoming PO covers max threshold flags alreadyCoveredByIncoming and keeps SKU with qty=1")
    void testGetRestockPrefill_AlreadyCoveredByIncoming() {
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        StockSummaryDto stock = StockSummaryDto.builder()
                .variantId(variantId1)
                .onHandQty(new BigDecimal("5"))
                .reservedQty(BigDecimal.ZERO)
                .availableQty(new BigDecimal("5"))
                .minimumQty(new BigDecimal("10"))
                .maximumQty(new BigDecimal("20"))
                .build();
        when(inventoryApi.getStockSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, stock));
        PurchaseOrderItem openItem = PurchaseOrderItem.builder()
                .variantId(variantId1)
                .quantityOrdered(new BigDecimal("15"))
                .quantityReceived(BigDecimal.ZERO)
                .build();
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(eq(List.of(variantId1)), any()))
                .thenReturn(List.of(openItem));
        when(supplierProductRepository.findByIdProductIdIn(anyCollection())).thenReturn(Collections.emptyList());

        PurchaseOrderRestockPrefillResponse response = purchaseOrderService.getRestockPrefill(List.of(variantId1));

        PurchaseOrderRestockPrefillResponse.PrefillItem item = response.getItems().get(0);
        assertTrue(item.isAlreadyCoveredByIncoming());
        assertEquals(BigDecimal.ZERO, item.getSuggestedQty());
        assertEquals(new BigDecimal("15"), item.getIncomingQty());
    }

    @Test
    @DisplayName("Restock Prefill - Discrete unit rounds fractional suggestedQty up to integer")
    void testGetRestockPrefill_DiscreteUnit_RoundsUpToInteger() {
        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, skuDto1));
        StockSummaryDto stock = StockSummaryDto.builder()
                .variantId(variantId1)
                .onHandQty(new BigDecimal("4.50"))
                .reservedQty(BigDecimal.ZERO)
                .availableQty(new BigDecimal("4.50"))
                .minimumQty(new BigDecimal("5"))
                .maximumQty(new BigDecimal("10"))
                .build();
        when(inventoryApi.getStockSummaries(List.of(variantId1))).thenReturn(Map.of(variantId1, stock));
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(eq(List.of(variantId1)), any()))
                .thenReturn(Collections.emptyList());
        when(supplierProductRepository.findByIdProductIdIn(anyCollection())).thenReturn(Collections.emptyList());

        PurchaseOrderRestockPrefillResponse response = purchaseOrderService.getRestockPrefill(List.of(variantId1));

        assertEquals(new BigDecimal("6"), response.getItems().get(0).getSuggestedQty());
    }

    @Test
    @DisplayName("Restock Prefill - Multiple SKUs from different suppliers leaves preferredSupplierId null and ignores INACTIVE suppliers")
    void testGetRestockPrefill_MultipleSkus_DisjointSuppliersAndInactiveFiltered() {
        UUID productId2 = UUID.randomUUID();
        CatalogSkuSummaryDto skuOtherProduct = CatalogSkuSummaryDto.builder()
                .variantId(variantId2)
                .productId(productId2)
                .sku("SKU-TOTO-02")
                .productName("Bồn cầu TOTO")
                .unit("cái")
                .status("ACTIVE")
                .build();

        UUID supplierId2 = UUID.randomUUID();
        UUID inactiveSupplierId = UUID.randomUUID();
        Supplier supplier2 = Supplier.builder()
                .supplierId(supplierId2)
                .supplierCode("SUP-002")
                .supplierName("TOTO Vietnam")
                .status(SupplierStatus.ACTIVE)
                .build();
        Supplier inactiveSupplier = Supplier.builder()
                .supplierId(inactiveSupplierId)
                .supplierCode("SUP-OLD")
                .supplierName("Inactive Supplier")
                .status(SupplierStatus.INACTIVE)
                .build();

        when(catalogApi.getSkuSummaries(List.of(variantId1, variantId2)))
                .thenReturn(Map.of(variantId1, skuDto1, variantId2, skuOtherProduct));
        when(inventoryApi.getStockSummaries(List.of(variantId1, variantId2))).thenReturn(Collections.emptyMap());
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(eq(List.of(variantId1, variantId2)), any()))
                .thenReturn(Collections.emptyList());

        SupplierProduct sp1 = SupplierProduct.builder()
                .id(SupplierProductId.builder().supplierId(supplierId).productId(productId1).build())
                .lastSupplyPrice(new BigDecimal("900000.00"))
                .createdAt(Instant.parse("2026-11-01T10:00:00Z"))
                .build();
        SupplierProduct sp2 = SupplierProduct.builder()
                .id(SupplierProductId.builder().supplierId(supplierId2).productId(productId2).build())
                .lastSupplyPrice(new BigDecimal("2500000.00"))
                .createdAt(Instant.parse("2026-11-02T10:00:00Z"))
                .build();
        SupplierProduct spInactive = SupplierProduct.builder()
                .id(SupplierProductId.builder().supplierId(inactiveSupplierId).productId(productId1).build())
                .lastSupplyPrice(new BigDecimal("800000.00"))
                .createdAt(Instant.parse("2026-11-05T10:00:00Z"))
                .build();

        when(supplierProductRepository.findByIdProductIdIn(anyCollection())).thenReturn(List.of(sp1, sp2, spInactive));
        when(supplierRepository.findAllById(Set.of(supplierId, supplierId2, inactiveSupplierId)))
                .thenReturn(List.of(activeSupplier, supplier2, inactiveSupplier));

        PurchaseOrderRestockPrefillResponse response = purchaseOrderService.getRestockPrefill(List.of(variantId1, variantId2));

        assertNull(response.getPreferredSupplierId());
        assertEquals(2, response.getCandidateSuppliers().size());
        assertTrue(response.getCandidateSuppliers().stream().noneMatch(s -> s.getSupplierId().equals(inactiveSupplierId)));
        assertTrue(response.getCandidateSuppliers().stream().noneMatch(PurchaseOrderRestockPrefillResponse.CandidateSupplier::isSuppliesAllSelected));
        assertEquals(2, response.getItems().size());
        assertEquals(new BigDecimal("900000.00"), response.getItems().get(0).getLastSupplyPrice());
        assertEquals(new BigDecimal("2500000.00"), response.getItems().get(1).getLastSupplyPrice());
    }

    @Test
    @DisplayName("Restock Prefill - Empty list or unknown SKU throws appropriate AppException")
    void testGetRestockPrefill_ValidationErrors() {
        AppException emptyEx = assertThrows(AppException.class,
                () -> purchaseOrderService.getRestockPrefill(Collections.emptyList()));
        assertEquals("SYS_002", emptyEx.getErrorCode().getCode());

        when(catalogApi.getSkuSummaries(List.of(variantId1))).thenReturn(Collections.emptyMap());
        AppException missingEx = assertThrows(AppException.class,
                () -> purchaseOrderService.getRestockPrefill(List.of(variantId1)));
        assertEquals(PurchasingErrorCode.SKU_NOT_FOUND.getCode(), missingEx.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Supplier Items - Optional keyword filters by SKU or product name case-insensitively")
    void testGetSupplierItems_FiltersByKeyword() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(Collections.emptyList());
        when(catalogApi.getAllActiveSkus()).thenReturn(List.of(skuDto1, skuDto2));

        List<SupplierItemOptionResponse> filtered = purchaseOrderService.getSupplierItems(supplierId, true, "inax");

        assertEquals(1, filtered.size());
        assertEquals("SKU-INAX-01", filtered.get(0).getSku());
    }

    @Test
    @DisplayName("Replenishment Candidates - Filters LOW_STOCK, flags coveredByIncoming, and sorts zero-stock first")
    void testGetReplenishmentCandidates_LowStockAndIncomingCoverage() {
        UUID catId = UUID.randomUUID();
        UUID productId2 = UUID.randomUUID();
        CatalogSkuSummaryDto otherSku = CatalogSkuSummaryDto.builder()
                .variantId(variantId2)
                .productId(productId2)
                .sku("SKU-OUT-02")
                .variantName("Bồn cầu 2 khối")
                .productName("Bồn cầu 2 khối")
                .unit("cái")
                .status("ACTIVE")
                .build();

        when(catalogApi.getAllActiveSkus()).thenReturn(List.of(skuDto1, otherSku));
        when(catalogApi.getProductCategoryIds(anyCollection()))
                .thenReturn(Map.of(productId1, catId, productId2, catId));
        when(catalogApi.getActiveCategories()).thenReturn(List.of(
                CatalogCategorySummaryDto.builder()
                        .categoryId(catId)
                        .categoryCode("CAT-01")
                        .categoryName("Thiết bị vệ sinh")
                        .status("ACTIVE")
                        .build()));
        when(inventoryApi.getStockSummaries(anyList())).thenReturn(Map.of(
                variantId1, StockSummaryDto.builder()
                        .variantId(variantId1)
                        .onHandQty(new BigDecimal("3"))
                        .reservedQty(BigDecimal.ZERO)
                        .availableQty(new BigDecimal("3"))
                        .minimumQty(new BigDecimal("5"))
                        .maximumQty(new BigDecimal("10"))
                        .build(),
                variantId2, StockSummaryDto.builder()
                        .variantId(variantId2)
                        .onHandQty(BigDecimal.ZERO)
                        .reservedQty(BigDecimal.ZERO)
                        .availableQty(BigDecimal.ZERO)
                        .minimumQty(new BigDecimal("4"))
                        .maximumQty(new BigDecimal("12"))
                        .build()));
        PurchaseOrderItem openItemForV1 = PurchaseOrderItem.builder()
                .variantId(variantId1)
                .quantityOrdered(new BigDecimal("10"))
                .quantityReceived(new BigDecimal("2"))
                .build();
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(anyList(), any()))
                .thenReturn(List.of(openItemForV1));

        PageResponse<ReplenishmentCandidateResponse> page = purchaseOrderService.getReplenishmentCandidates(
                ReplenishmentCandidateFilterRequest.builder()
                        .categoryId(catId)
                        .stockCondition(StockConditionFilter.LOW_STOCK)
                        .page(0)
                        .size(20)
                        .build());

        assertEquals(2, page.getTotalElements());
        // variantId2 (available 0) sorted before variantId1 (available 3)
        ReplenishmentCandidateResponse first = page.getItems().get(0);
        assertEquals(variantId2, first.variantId());
        assertEquals(new BigDecimal("12"), first.suggestedQty());
        assertFalse(first.coveredByIncoming());

        ReplenishmentCandidateResponse second = page.getItems().get(1);
        assertEquals(variantId1, second.variantId());
        assertTrue(second.coveredByIncoming());
        assertEquals(new BigDecimal("8"), second.incomingQty());
    }

    @Test
    @DisplayName("Replenishment Candidates - Supplier filter respects includeUnlinkedSkus and BELOW_QTY threshold")
    void testGetReplenishmentCandidates_SupplierAndBelowQty() {
        UUID productId2 = UUID.randomUUID();
        CatalogSkuSummaryDto unlinkedSku = CatalogSkuSummaryDto.builder()
                .variantId(variantId2)
                .productId(productId2)
                .sku("SKU-UNLINKED")
                .variantName("Sen tắm")
                .productName("Sen tắm")
                .unit("bộ")
                .status("ACTIVE")
                .build();

        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(List.of(
                SupplierProduct.builder()
                        .id(SupplierProductId.builder().supplierId(supplierId).productId(productId1).build())
                        .build()));
        when(catalogApi.getAllActiveSkus()).thenReturn(List.of(skuDto1, unlinkedSku));
        when(catalogApi.getProductCategoryIds(anyCollection())).thenReturn(Collections.emptyMap());
        when(catalogApi.getActiveCategories()).thenReturn(Collections.emptyList());
        when(inventoryApi.getStockSummaries(anyList())).thenReturn(Map.of(
                variantId1, StockSummaryDto.builder()
                        .variantId(variantId1)
                        .onHandQty(new BigDecimal("8"))
                        .reservedQty(BigDecimal.ZERO)
                        .availableQty(new BigDecimal("8"))
                        .minimumQty(new BigDecimal("2"))
                        .build(),
                variantId2, StockSummaryDto.builder()
                        .variantId(variantId2)
                        .onHandQty(new BigDecimal("15"))
                        .reservedQty(BigDecimal.ZERO)
                        .availableQty(new BigDecimal("15"))
                        .minimumQty(new BigDecimal("2"))
                        .build()));
        when(purchaseOrderItemRepository.findOpenItemsByVariantIds(anyList(), any()))
                .thenReturn(Collections.emptyList());

        PageResponse<ReplenishmentCandidateResponse> linkedOnly = purchaseOrderService.getReplenishmentCandidates(
                ReplenishmentCandidateFilterRequest.builder()
                        .supplierId(supplierId)
                        .stockCondition(StockConditionFilter.BELOW_QTY)
                        .thresholdQty(new BigDecimal("10"))
                        .includeUnlinkedSkus(false)
                        .build());

        assertEquals(1, linkedOnly.getTotalElements());
        assertEquals(variantId1, linkedOnly.getItems().get(0).variantId());
        assertTrue(linkedOnly.getItems().get(0).linkedToSupplier());

        PageResponse<ReplenishmentCandidateResponse> withUnlinked = purchaseOrderService.getReplenishmentCandidates(
                ReplenishmentCandidateFilterRequest.builder()
                        .supplierId(supplierId)
                        .stockCondition(StockConditionFilter.ABOVE_QTY)
                        .thresholdQty(new BigDecimal("10"))
                        .includeUnlinkedSkus(true)
                        .build());

        assertEquals(1, withUnlinked.getTotalElements());
        assertEquals(variantId2, withUnlinked.getItems().get(0).variantId());
        assertFalse(withUnlinked.getItems().get(0).linkedToSupplier());
    }
}