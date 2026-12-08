package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.ReplenishmentCandidateFilterRequest;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.RfqCodeGenerator;
import com.aquasuite.ims.service.purchasing.impl.QuotationRequestServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReplenishmentContractRoleTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @Mock private QuotationRequestRepository rfqRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private SupplierProductRepository supplierProductRepository;
    @Mock private CatalogLookupService catalogApi;
    @Mock private InventoryService inventoryApi;
    @Mock private PurchaseOrderTrackingQueryService trackingQueryService;
    @Mock private IamQueryService iamApi;
    @Mock private RfqCodeGenerator rfqCodeGenerator;
    @Mock private SupplierContractRepository contractRepository;
    @Mock private PurchaseOrderRepository purchaseOrderRepository;

    private QuotationRequestServiceImpl service;
    private UUID supplierId;
    private UUID categoryId;
    private UUID variantContractId;
    private UUID variantNoContractId;

    @BeforeEach
    void setUp() {
        service = new QuotationRequestServiceImpl(
                rfqRepository, supplierRepository, supplierProductRepository,
                catalogApi, inventoryApi, trackingQueryService, iamApi,
                rfqCodeGenerator, new PurchaseOrderCalculator());
        service.setSupplierContractRepository(contractRepository);
        service.setContractUsageQuery(new ContractUsageQuery(purchaseOrderRepository));
        service.setPurchasingClock(Clock.fixed(TODAY.atTime(2, 0).atZone(ZONE).toInstant(), ZONE));

        supplierId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        UUID product1 = UUID.randomUUID();
        UUID product2 = UUID.randomUUID();
        variantContractId = UUID.randomUUID();
        variantNoContractId = UUID.randomUUID();

        lenient().when(catalogApi.getAllActiveSkus()).thenReturn(List.of(
                CatalogSkuSummaryDto.builder().variantId(variantContractId).productId(product1).sku("SKU-HD").variantName("Sen HD").productName("Sen HD").unit("cái").status("ACTIVE").build(),
                CatalogSkuSummaryDto.builder().variantId(variantNoContractId).productId(product2).sku("SKU-NO").variantName("Sen No").productName("Sen No").unit("cái").status("ACTIVE").build()));
        lenient().when(catalogApi.getProductCategoryIds(any())).thenReturn(Map.of(product1, categoryId, product2, categoryId));
        lenient().when(catalogApi.getActiveCategories()).thenReturn(List.of(
                CatalogCategorySummaryDto.builder().categoryId(categoryId).categoryName("Sen vòi").build()));
        lenient().when(inventoryApi.getStockSummaries(any())).thenReturn(Map.of(
                variantContractId, StockSummaryDto.builder().variantId(variantContractId).onHandQty(BigDecimal.ONE).reservedQty(BigDecimal.ZERO).availableQty(BigDecimal.ONE).minimumQty(new BigDecimal("5")).maximumQty(new BigDecimal("20")).build(),
                variantNoContractId, StockSummaryDto.builder().variantId(variantNoContractId).onHandQty(BigDecimal.ONE).reservedQty(BigDecimal.ZERO).availableQty(BigDecimal.ONE).minimumQty(new BigDecimal("5")).maximumQty(new BigDecimal("20")).build()));
        lenient().when(trackingQueryService.findLinesByVariantIds(any(), anyBoolean())).thenReturn(List.of());
        lenient().when(trackingQueryService.findOpenRfqSummariesByVariantIds(any())).thenReturn(Map.of());

        UUID contractId = UUID.randomUUID();
        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(contractId)
                .contractCode("HD-01")
                .supplierId(supplierId)
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(TODAY.minusDays(5))
                .effectiveTo(TODAY.plusDays(30))
                .build();
        contract.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantContractId)
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .unitPrice(new BigDecimal("500000"))
                .contractQty(new BigDecimal("10"))
                .build());

        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-1")
                .supplierContractId(contractId)
                .status(PurchaseOrderStatus.CONFIRMED)
                .build();
        po.addItem(PurchaseOrderItem.builder()
                .variantId(variantContractId).quantityOrdered(new BigDecimal("3")).unitCost(new BigDecimal("500000")).build());

        when(contractRepository.findEffectiveContractsOnDate(null, TODAY)).thenReturn(List.of(contract));
        when(purchaseOrderRepository.findBySupplierContractIdIn(List.of(contractId))).thenReturn(List.of(po));
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ACCOUNTANT / SHOP_OWNER nhận hasContract + contractRemainingQty, SALES_STAFF chỉ nhận hasContract (contractRemainingQty=null)")
    void masksContractRemainingQtyForSalesStaff() {
        ReplenishmentCandidateFilterRequest filter = ReplenishmentCandidateFilterRequest.builder()
                .stockCondition(StockConditionFilter.LOW_STOCK)
                .build();

        // 1. ACCOUNTANT -> thấy remaining = 7
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "acc", "pw", List.of(new SimpleGrantedAuthority("ROLE_ACCOUNTANT"))));
        PageResponse<ReplenishmentCandidateResponse> accPage = service.getReplenishmentCandidates(filter);
        ReplenishmentCandidateResponse accHd = accPage.getItems().stream()
                .filter(i -> i.variantId().equals(variantContractId)).findFirst().orElseThrow();
        ReplenishmentCandidateResponse accNo = accPage.getItems().stream()
                .filter(i -> i.variantId().equals(variantNoContractId)).findFirst().orElseThrow();
        assertTrue(accHd.hasContract());
        assertEquals(0, new BigDecimal("7").compareTo(accHd.contractRemainingQty()));
        assertFalse(accNo.hasContract());
        assertNull(accNo.contractRemainingQty());

        // 2. SALES_STAFF -> vẫn thấy hasContract = true nhưng contractRemainingQty = null
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "sales", "pw", List.of(new SimpleGrantedAuthority("ROLE_SALES_STAFF"))));
        PageResponse<ReplenishmentCandidateResponse> salesPage = service.getReplenishmentCandidates(filter);
        ReplenishmentCandidateResponse salesHd = salesPage.getItems().stream()
                .filter(i -> i.variantId().equals(variantContractId)).findFirst().orElseThrow();
        assertTrue(salesHd.hasContract());
        assertNull(salesHd.contractRemainingQty());
    }
}
