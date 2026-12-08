package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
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
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfirmPoContractCapTest {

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
    private UUID poId;
    private UUID variantId;
    private UUID userId;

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
        poService.setPurchasingClock(Clock.fixed(TODAY.atTime(9, 0).atZone(ZONE).toInstant(), ZONE));
        poService.setSupplierContractRepository(supplierContractRepository);
        poService.setContractPriceResolver(new ContractPriceResolver(new ContractEffectiveStatusResolver()));
        poService.setContractUsageQuery(new ContractUsageQuery(purchaseOrderRepository));

        supplierId = UUID.randomUUID();
        contractId = UUID.randomUUID();
        poId = UUID.randomUUID();
        variantId = UUID.randomUUID();
        userId = UUID.randomUUID();

        lenient().when(iamApi.getCurrentUserId()).thenReturn(userId);
        lenient().when(iamApi.getUserById(userId)).thenReturn(UserSummaryDto.builder().id(userId).fullName("Owner").build());
        lenient().when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(Supplier.builder()
                .supplierId(supplierId).supplierCode("SUP-1").supplierName("Toto").status(SupplierStatus.ACTIVE).build()));
        lenient().when(catalogApi.getSkuSummaries(any())).thenReturn(Map.of(variantId, CatalogSkuSummaryDto.builder()
                .variantId(variantId).productId(UUID.randomUUID()).sku("SKU-CAP").productName("Sen vòi").unit("cái").status("ACTIVE").build()));
        lenient().when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private SupplierContract buildContract(BigDecimal contractQty, BigDecimal maxTotalAmount, SupplierContractStatus status, LocalDate effectiveTo) {
        SupplierContract c = SupplierContract.builder()
                .supplierContractId(contractId)
                .contractCode("HD-202612-0002")
                .supplierId(supplierId)
                .status(status)
                .effectiveFrom(TODAY.minusDays(10))
                .effectiveTo(effectiveTo)
                .commitmentType(ContractCommitmentType.COMMITTED)
                .paymentType(ContractPaymentType.ON_DELIVERY)
                .currency("VND")
                .maxTotalAmount(maxTotalAmount)
                .build();
        c.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantId)
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000"))
                .contractQty(contractQty)
                .build());
        return c;
    }

    private PurchaseOrder buildDraftPo(BigDecimal qty, BigDecimal unitCost) {
        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(poId)
                .poCode("PO-202612-0020")
                .supplierId(supplierId)
                .supplierContractId(contractId)
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(TODAY)
                .version(0)
                .build();
        po.addItem(PurchaseOrderItem.builder()
                .purchaseOrderItemId(UUID.randomUUID())
                .variantId(variantId)
                .sku("SKU-CAP")
                .productName("Sen vòi")
                .unit("cái")
                .quantityOrdered(qty)
                .unitCost(unitCost)
                .priceSource(PoPriceSource.CONTRACT)
                .build());
        return po;
    }

    @Test
    @DisplayName("Confirm PO trong hạn mức: khóa PO trước rồi khóa Hợp đồng và chuyển CONFIRMED")
    void confirmWithinCapLocksPoThenContractAndConfirms() {
        SupplierContract contract = buildContract(new BigDecimal("10"), new BigDecimal("15000000"),
                SupplierContractStatus.ACTIVE, TODAY.plusDays(30));
        PurchaseOrder draft = buildDraftPo(new BigDecimal("4"), new BigDecimal("1000000"));
        PurchaseOrder existingConfirmed = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-OLD")
                .supplierId(supplierId)
                .supplierContractId(contractId)
                .status(PurchaseOrderStatus.CONFIRMED)
                .build();
        existingConfirmed.addItem(PurchaseOrderItem.builder()
                .variantId(variantId).quantityOrdered(new BigDecimal("5")).unitCost(new BigDecimal("1000000")).build());

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(draft));
        when(purchaseOrderRepository.findByIdForUpdate(poId)).thenReturn(Optional.of(draft));
        when(supplierContractRepository.findByIdForUpdate(contractId)).thenReturn(Optional.of(contract));
        when(purchaseOrderRepository.findBySupplierContractIdOrderByCreatedAtDesc(contractId))
                .thenReturn(List.of(existingConfirmed, draft));

        PurchaseOrderResponse res = poService.confirmPurchaseOrder(poId);
        assertEquals(PurchaseOrderStatus.CONFIRMED, res.getStatus());

        InOrder lockOrder = inOrder(purchaseOrderRepository, supplierContractRepository);
        lockOrder.verify(purchaseOrderRepository).findByIdForUpdate(poId);
        lockOrder.verify(supplierContractRepository).findByIdForUpdate(contractId);
    }

    @Test
    @DisplayName("Confirm PO vượt SL cam kết còn lại -> PO_CONTRACT_CAP_EXCEEDED (409)")
    void confirmExceedingContractQtyThrowsCapExceeded() {
        SupplierContract contract = buildContract(new BigDecimal("10"), null,
                SupplierContractStatus.ACTIVE, TODAY.plusDays(30));
        PurchaseOrder draft = buildDraftPo(new BigDecimal("6"), new BigDecimal("1000000"));
        PurchaseOrder existingConfirmed = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-OLD")
                .supplierId(supplierId)
                .supplierContractId(contractId)
                .status(PurchaseOrderStatus.CONFIRMED)
                .build();
        existingConfirmed.addItem(PurchaseOrderItem.builder()
                .variantId(variantId).quantityOrdered(new BigDecimal("5")).unitCost(new BigDecimal("1000000")).build());

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(draft));
        when(purchaseOrderRepository.findByIdForUpdate(poId)).thenReturn(Optional.of(draft));
        when(supplierContractRepository.findByIdForUpdate(contractId)).thenReturn(Optional.of(contract));
        when(purchaseOrderRepository.findBySupplierContractIdOrderByCreatedAtDesc(contractId))
                .thenReturn(List.of(existingConfirmed));

        AppException ex = assertThrows(AppException.class, () -> poService.confirmPurchaseOrder(poId));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_CAP_EXCEEDED, ex.getErrorCode());
    }

    @Test
    @DisplayName("Confirm PO vượt maxTotalAmount còn lại -> PO_CONTRACT_CAP_EXCEEDED (409)")
    void confirmExceedingMaxTotalAmountThrowsCapExceeded() {
        SupplierContract contract = buildContract(null, new BigDecimal("8000000"),
                SupplierContractStatus.ACTIVE, TODAY.plusDays(30));
        PurchaseOrder draft = buildDraftPo(new BigDecimal("4"), new BigDecimal("1000000"));
        PurchaseOrder completedPo = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-DONE")
                .supplierId(supplierId)
                .supplierContractId(contractId)
                .status(PurchaseOrderStatus.COMPLETED)
                .build();
        completedPo.addItem(PurchaseOrderItem.builder()
                .variantId(variantId)
                .quantityOrdered(new BigDecimal("6"))
                .quantityReceived(new BigDecimal("5")) // COMPLETED chỉ tính thực nhận = 5M
                .unitCost(new BigDecimal("1000000"))
                .build());

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(draft));
        when(purchaseOrderRepository.findByIdForUpdate(poId)).thenReturn(Optional.of(draft));
        when(supplierContractRepository.findByIdForUpdate(contractId)).thenReturn(Optional.of(contract));
        when(purchaseOrderRepository.findBySupplierContractIdOrderByCreatedAtDesc(contractId))
                .thenReturn(List.of(completedPo));

        AppException ex = assertThrows(AppException.class, () -> poService.confirmPurchaseOrder(poId));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_CAP_EXCEEDED, ex.getErrorCode());
    }

    @Test
    @DisplayName("Confirm PO khi hợp đồng đã hết hạn hoặc bị chấm dứt -> PO_CONTRACT_NOT_EFFECTIVE (409)")
    void confirmWhenContractExpiredOrTerminatedThrowsNotEffective() {
        SupplierContract expired = buildContract(new BigDecimal("10"), null,
                SupplierContractStatus.ACTIVE, TODAY.minusDays(1));
        PurchaseOrder draft = buildDraftPo(BigDecimal.ONE, new BigDecimal("1000000"));

        when(purchaseOrderRepository.findById(poId)).thenReturn(Optional.of(draft));
        when(purchaseOrderRepository.findByIdForUpdate(poId)).thenReturn(Optional.of(draft));
        when(supplierContractRepository.findByIdForUpdate(contractId)).thenReturn(Optional.of(expired));

        AppException ex1 = assertThrows(AppException.class, () -> poService.confirmPurchaseOrder(poId));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_NOT_EFFECTIVE, ex1.getErrorCode());

        SupplierContract terminated = buildContract(new BigDecimal("10"), null,
                SupplierContractStatus.TERMINATED, TODAY.plusDays(10));
        when(supplierContractRepository.findByIdForUpdate(contractId)).thenReturn(Optional.of(terminated));

        AppException ex2 = assertThrows(AppException.class, () -> poService.confirmPurchaseOrder(poId));
        assertEquals(PurchasingErrorCode.PO_CONTRACT_NOT_EFFECTIVE, ex2.getErrorCode());
    }
}
