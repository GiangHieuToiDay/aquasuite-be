package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.ApplyQuotationToPoRequest;
import com.aquasuite.ims.dto.purchasing.request.CreatePoFromContractRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.response.ApplyContractResultResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.enums.purchasing.PoPriceSource;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.purchasing.helper.ContractEffectiveStatusResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractPriceResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery;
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
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PoFromContractServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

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
    @Mock private SupplierContractRepository supplierContractRepository;

    private PurchaseOrderServiceImpl poService;
    private UUID supplierId;
    private UUID contractId;
    private UUID variantId1;
    private UUID variantId2;
    private UUID variantIdOutside;
    private UUID userId;
    private Supplier activeSupplier;
    private CatalogSkuSummaryDto sku1;
    private CatalogSkuSummaryDto sku2;
    private CatalogSkuSummaryDto skuOutside;

    @BeforeEach
    void setUp() {
        poService = new PurchaseOrderServiceImpl(
                purchaseOrderRepository,
                purchaseOrderItemRepository,
                supplierRepository,
                supplierProductRepository,
                catalogApi,
                inventoryApi,
                iamApi,
                poCodeGenerator,
                new PurchaseOrderCalculator(),
                new PurchaseOrderPdfService(),
                supplierQuotationRepository,
                quotationRequestRepository,
                rfqService,
                new QuotationPriceResolver());
        Clock fixedClock = Clock.fixed(TODAY.atTime(9, 0).atZone(ZONE).toInstant(), ZONE);
        poService.setPurchasingClock(fixedClock);
        poService.setSupplierContractRepository(supplierContractRepository);
        poService.setContractPriceResolver(new ContractPriceResolver(new ContractEffectiveStatusResolver()));
        poService.setContractUsageQuery(new ContractUsageQuery(purchaseOrderRepository));

        supplierId = UUID.randomUUID();
        contractId = UUID.randomUUID();
        variantId1 = UUID.randomUUID();
        variantId2 = UUID.randomUUID();
        variantIdOutside = UUID.randomUUID();
        userId = UUID.randomUUID();

        activeSupplier = Supplier.builder()
                .supplierId(supplierId).supplierCode("SUP-INAX").supplierName("Inax").status(SupplierStatus.ACTIVE).build();
        sku1 = CatalogSkuSummaryDto.builder()
                .variantId(variantId1).productId(UUID.randomUUID()).sku("SKU-1").productName("Vòi 1").unit("cái").status("ACTIVE").build();
        sku2 = CatalogSkuSummaryDto.builder()
                .variantId(variantId2).productId(UUID.randomUUID()).sku("SKU-2").productName("Vòi 2").unit("cái").status("ACTIVE").build();
        skuOutside = CatalogSkuSummaryDto.builder()
                .variantId(variantIdOutside).productId(UUID.randomUUID()).sku("SKU-OUT").productName("Ngoài HD").unit("cái").status("ACTIVE").build();

        lenient().when(iamApi.getCurrentUserId()).thenReturn(userId);
        lenient().when(iamApi.getUserById(userId)).thenReturn(UserSummaryDto.builder().id(userId).fullName("Owner").build());
        lenient().when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        lenient().when(poCodeGenerator.generatePoCode()).thenReturn("PO-202612-0010");
        lenient().when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(purchaseOrderRepository.findBySupplierContractIdOrderByCreatedAtDesc(contractId)).thenReturn(List.of());
    }

    private SupplierContract buildEffectiveContract() {
        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(contractId)
                .contractCode("HD-202612-0001")
                .supplierId(supplierId)
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(TODAY.minusDays(5))
                .effectiveTo(TODAY.plusDays(60))
                .commitmentType(ContractCommitmentType.COMMITTED)
                .paymentType(ContractPaymentType.NET_DAYS)
                .paymentDays(30)
                .currency("VND")
                .priceIncludesVat(true)
                .vatRate(BigDecimal.TEN)
                .maxTotalAmount(new BigDecimal("10000000"))
                .build();
        contract.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantId1)
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000")) // 909090.9091 ex VAT
                .contractQty(new BigDecimal("5"))
                .build());
        contract.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantId2)
                .uom("hộp")
                .conversionFactor(new BigDecimal("2"))
                .unitPrice(new BigDecimal("220000")) // ex VAT 200000 / 2 = 100000
                .contractQty(new BigDecimal("10"))
                .build());
        return contract;
    }

    @Test
    @DisplayName("Tạo PO từ hợp đồng: gộp dòng trùng SKU, khóa giá CONTRACT + snapshot payment terms, skip SKU ngoài hợp đồng")
    void createDraftFromContractMergesDuplicatesLocksPriceAndSnapshotsPaymentTerms() {
        SupplierContract contract = buildEffectiveContract();
        when(supplierContractRepository.findById(contractId)).thenReturn(Optional.of(contract));
        when(catalogApi.getSkuSummaries(any())).thenReturn(Map.of(
                variantId1, sku1,
                variantIdOutside, skuOutside));

        CreatePoFromContractRequest req = CreatePoFromContractRequest.builder()
                .supplierContractId(contractId)
                .items(List.of(
                        CreatePoFromContractRequest.PoContractLineRequest.builder()
                                .variantId(variantId1).quantity(new BigDecimal("2")).build(),
                        CreatePoFromContractRequest.PoContractLineRequest.builder()
                                .variantId(variantId1).quantity(new BigDecimal("1")).build(),
                        CreatePoFromContractRequest.PoContractLineRequest.builder()
                                .variantId(variantIdOutside).quantity(new BigDecimal("2")).build()))
                .build();

        ApplyContractResultResponse res = poService.createDraftFromContract(req);

        assertEquals(1, res.appliedItems().size());
        assertEquals(1, res.skippedItems().size());
        assertEquals("SKU-OUT", res.skippedItems().get(0).sku());

        PurchaseOrderResponse po = res.purchaseOrder();
        assertEquals(contractId, po.getSupplierContractId());
        assertEquals("HD-202612-0001", po.getSupplierContractCode());
        assertEquals(ContractPaymentType.NET_DAYS, po.getPaymentType());
        assertEquals(30, po.getPaymentDays());
        assertEquals(1, po.getItems().size());
        assertEquals(0, new BigDecimal("3").compareTo(po.getItems().get(0).getQuantity()));
        assertEquals(0, new BigDecimal("909090.9091").compareTo(po.getItems().get(0).getUnitCost()));
        assertEquals(PoPriceSource.CONTRACT, po.getItems().get(0).getPriceSource());
        assertThat(po.getWarnings()).isNullOrEmpty();
    }

    @Test
    @DisplayName("DRAFT vượt hạn mức hợp đồng vẫn tạo được nhưng trả cảnh báo không chặn")
    void createDraftFromContractOverCapReturnsNonBlockingWarnings() {
        SupplierContract contract = buildEffectiveContract();
        when(supplierContractRepository.findById(contractId)).thenReturn(Optional.of(contract));
        when(catalogApi.getSkuSummaries(any())).thenReturn(Map.of(variantId1, sku1));

        CreatePoFromContractRequest req = CreatePoFromContractRequest.builder()
                .supplierContractId(contractId)
                .items(List.of(CreatePoFromContractRequest.PoContractLineRequest.builder()
                        .variantId(variantId1).quantity(new BigDecimal("12")).build()))
                .build();

        ApplyContractResultResponse res = poService.createDraftFromContract(req);

        assertEquals(PurchaseOrderStatus.DRAFT, res.purchaseOrder().getStatus());
        assertThat(res.warnings()).hasSize(2);
    }

    @Test
    @DisplayName("updateDraft trên PO hợp đồng: khóa unitCost + từ chối SKU ngoài hợp đồng")
    void updateDraftOnContractPoLocksUnitCostAndRejectsOutsideSku() {
        SupplierContract contract = buildEffectiveContract();
        UUID poId = UUID.randomUUID();
        UUID contractItem1Id = contract.getItems().get(0).getSupplierContractItemId();

        PurchaseOrder existing = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .poCode("PO-202612-0010")
                .supplierId(supplierId)
                .supplierContractId(contractId)
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(TODAY)
                .version(0)
                .build();
        existing.addItem(PurchaseOrderItem.builder()
                .purchaseOrderItemId(UUID.randomUUID())
                .variantId(variantId1)
                .sku("SKU-1")
                .productName("Vòi 1")
                .unit("cái")
                .quantityOrdered(new BigDecimal("2"))
                .unitCost(new BigDecimal("909090.9091"))
                .priceSource(PoPriceSource.CONTRACT)
                .sourceContractItemId(contractItem1Id)
                .build());

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(existing));
        when(supplierContractRepository.findById(contractId)).thenReturn(Optional.of(contract));
        when(catalogApi.getSkuSummaries(any())).thenReturn(Map.of(
                variantId1, sku1,
                variantId2, sku2,
                variantIdOutside, skuOutside));

        // 1. Client thử sửa unitCost về 1 VND nhưng giá hợp đồng vẫn phải được khóa nguyên vẹn
        UpdatePurchaseOrderRequest validEdit = UpdatePurchaseOrderRequest.builder()
                .version(0)
                .items(List.of(
                        UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest.builder()
                                .variantId(variantId1)
                                .quantity(new BigDecimal("4"))
                                .unitCost(BigDecimal.ONE)
                                .build(),
                        UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest.builder()
                                .variantId(variantId2)
                                .quantity(new BigDecimal("2"))
                                .unitCost(BigDecimal.ONE)
                                .build()))
                .build();

        PurchaseOrderResponse updated = poService.updateDraft(poId, validEdit);
        assertEquals(2, updated.getItems().size());
        assertEquals(0, new BigDecimal("909090.9091").compareTo(updated.getItems().get(0).getUnitCost()));
        assertEquals(PoPriceSource.CONTRACT, updated.getItems().get(0).getPriceSource());
        assertEquals(0, new BigDecimal("100000.0000").compareTo(updated.getItems().get(1).getUnitCost()));
        assertEquals(PoPriceSource.CONTRACT, updated.getItems().get(1).getPriceSource());

        // 2. Client thử thêm SKU ngoài hợp đồng -> PO_CONTRACT_SKU_NOT_ALLOWED (400)
        UpdatePurchaseOrderRequest invalidSkuReq = UpdatePurchaseOrderRequest.builder()
                .version(0)
                .items(List.of(UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest.builder()
                        .variantId(variantIdOutside)
                        .quantity(BigDecimal.ONE)
                        .unitCost(new BigDecimal("50000"))
                        .build()))
                .build();
        AppException ex = assertThrows(AppException.class, () -> poService.updateDraft(poId, invalidSkuReq));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_SKU_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    @DisplayName("applyQuotationToDraft trên PO hợp đồng trả về PO_CONTRACT_PRICE_LOCKED (409)")
    void applyQuotationOnContractPoThrowsPriceLocked() {
        UUID poId = UUID.randomUUID();
        PurchaseOrder contractPo = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .poCode("PO-202612-0010")
                .supplierId(supplierId)
                .supplierContractId(contractId)
                .status(PurchaseOrderStatus.DRAFT)
                .version(0)
                .build();
        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(contractPo));

        ApplyQuotationToPoRequest req = ApplyQuotationToPoRequest.builder()
                .supplierQuotationId(UUID.randomUUID())
                .version(0)
                .build();

        AppException ex = assertThrows(AppException.class, () -> poService.applyQuotationToDraft(poId, req));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_PRICE_LOCKED, ex.getErrorCode());
    }
}
