package com.aquasuite.ims.service.inventory;

import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.inventory.response.VariantInboundDetailResponse;
import com.aquasuite.ims.dto.purchasing.response.VariantPurchaseOrderLineView;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.repository.inventory.GoodsReceiptItemRepository;
import com.aquasuite.ims.repository.inventory.GoodsReceiptRepository;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.StockMovementRepository;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.impl.InventoryInboundTrackingServiceImpl;
import com.aquasuite.ims.service.purchasing.PurchaseOrderTrackingQueryService;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

/**
 * PR 1 Cost Masking Test:
 * Xác minh {@link InventoryInboundTrackingServiceImpl#getVariantPurchaseOrders} ẩn unitCost khi caller là SALES_STAFF
 * và vẫn trả đầy đủ unitCost khi caller là ACCOUNTANT hoặc SHOP_OWNER.
 */
@ExtendWith(MockitoExtension.class)
class InventoryInboundTrackingSecurityTest {

    @Mock private InventoryRepository inventoryRepository;
    @Mock private GoodsReceiptRepository goodsReceiptRepository;
    @Mock private GoodsReceiptItemRepository goodsReceiptItemRepository;
    @Mock private StockMovementRepository stockMovementRepository;
    @Mock private PurchaseOrderTrackingQueryService poTrackingQueryService;
    @Mock private SalesQueryService salesQueryService;
    @Mock private IamQueryService iamApi;

    private InventoryInboundTrackingServiceImpl service;

    private final UUID variantId = UUID.randomUUID();
    private final UUID poId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new InventoryInboundTrackingServiceImpl(
                inventoryRepository,
                goodsReceiptRepository,
                goodsReceiptItemRepository,
                stockMovementRepository,
                poTrackingQueryService,
                salesQueryService,
                iamApi,
                new ObjectMapper());

        Inventory inv = Inventory.builder()
                .inventoryId(UUID.randomUUID())
                .variantId(variantId)
                .warehouseCode("WH_MAIN")
                .onHandQty(BigDecimal.valueOf(5))
                .reservedQty(BigDecimal.ZERO)
                .minimumQty(BigDecimal.valueOf(10))
                .build();
        when(inventoryRepository.findByVariantId(variantId)).thenReturn(Optional.of(inv));

        VariantPurchaseOrderLineView poLine = VariantPurchaseOrderLineView.builder()
                .purchaseOrderId(poId)
                .purchaseOrderItemId(UUID.randomUUID())
                .poCode("PO-202612-0001")
                .status("CONFIRMED")
                .statusLabel("Đã xác nhận")
                .supplierId(UUID.randomUUID())
                .supplierCode("SUP-01")
                .supplierName("Inax Vietnam")
                .orderDate(LocalDate.now())
                .expectedDate(LocalDate.now().plusDays(3))
                .unit("cái")
                .orderedQty(BigDecimal.TEN)
                .receivedQty(BigDecimal.ZERO)
                .unitCost(new BigDecimal("850000.00"))
                .build();
        when(poTrackingQueryService.findLinesByVariantIds(List.of(variantId), false))
                .thenReturn(List.of(poLine));
        when(goodsReceiptRepository.findByPurchaseOrderIdInOrderByCreatedAtDesc(Set.of(poId)))
                .thenReturn(List.of());
    }

    @Test
    @DisplayName("SALES_STAFF xem tiến độ Đang về nhưng unitCost bị mask thành null")
    void salesStaffDoesNotReceiveUnitCost() {
        when(iamApi.getCurrentUser()).thenReturn(UserSummaryDto.builder()
                .id(UUID.randomUUID())
                .username("sales01")
                .roles(List.of("SALES_STAFF"))
                .build());

        VariantInboundDetailResponse detail = service.getVariantPurchaseOrders(variantId, false);
        assertEquals(1, detail.purchaseOrders().size());
        assertNull(detail.purchaseOrders().get(0).unitCost());
    }

    @Test
    @DisplayName("ACCOUNTANT và SHOP_OWNER thấy đầy đủ unitCost")
    void accountantAndOwnerSeeUnitCost() {
        when(iamApi.getCurrentUser()).thenReturn(UserSummaryDto.builder()
                .id(UUID.randomUUID())
                .username("acc01")
                .roles(List.of("ACCOUNTANT"))
                .build());

        VariantInboundDetailResponse accountantView = service.getVariantPurchaseOrders(variantId, false);
        assertEquals(new BigDecimal("850000.00"), accountantView.purchaseOrders().get(0).unitCost());

        when(iamApi.getCurrentUser()).thenReturn(UserSummaryDto.builder()
                .id(UUID.randomUUID())
                .username("owner01")
                .roles(List.of("SHOP_OWNER"))
                .build());

        VariantInboundDetailResponse ownerView = service.getVariantPurchaseOrders(variantId, false);
        assertEquals(new BigDecimal("850000.00"), ownerView.purchaseOrders().get(0).unitCost());
    }
}
