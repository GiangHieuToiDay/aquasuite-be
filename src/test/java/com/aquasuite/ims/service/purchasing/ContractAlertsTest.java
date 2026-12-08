package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.purchasing.request.SupplierContractFilterRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractAlertResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractListItemResponse;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.purchasing.ContractAlertType;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.integration.storage.PrivateObjectStorageService;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractAmendmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractAttachmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.repository.purchasing.SupplierVariantMappingRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.purchasing.helper.ContractAlertEvaluator;
import com.aquasuite.ims.service.purchasing.helper.ContractCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.ContractEffectiveStatusResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractOverlapChecker;
import com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery;
import com.aquasuite.ims.service.purchasing.impl.SupplierContractServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContractAlertsTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @Mock private SupplierContractRepository contractRepository;
    @Mock private SupplierContractAmendmentRepository amendmentRepository;
    @Mock private SupplierContractAttachmentRepository attachmentRepository;
    @Mock private SupplierVariantMappingRepository mappingRepository;
    @Mock private SupplierQuotationRepository quotationRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private CatalogLookupService catalogApi;
    @Mock private IamQueryService iamApi;
    @Mock private ContractCodeGenerator codeGenerator;
    @Mock private PrivateObjectStorageService storageService;
    @Mock private PurchaseOrderRepository purchaseOrderRepository;

    private SupplierContractServiceImpl service;
    private UUID supplierId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        ContractEffectiveStatusResolver effResolver = new ContractEffectiveStatusResolver();
        service = new SupplierContractServiceImpl(
                contractRepository,
                amendmentRepository,
                attachmentRepository,
                mappingRepository,
                quotationRepository,
                supplierRepository,
                catalogApi,
                iamApi,
                codeGenerator,
                effResolver,
                new ContractOverlapChecker(contractRepository),
                storageService);
        service.setPurchaseOrderRepository(purchaseOrderRepository);
        service.setContractUsageQuery(new ContractUsageQuery(purchaseOrderRepository));
        service.setContractAlertEvaluator(new ContractAlertEvaluator(30, 60, new BigDecimal("80"), new BigDecimal("80")));
        service.setPurchasingClock(Clock.fixed(TODAY.atTime(9, 0).atZone(ZONE).toInstant(), ZONE));

        supplierId = UUID.randomUUID();
        variantId = UUID.randomUUID();
    }

    @Test
    @DisplayName("Cảnh báo hợp đồng: sắp hết hạn, COMMITTED chậm tiến độ và tiêu thụ gần chạm trần >= 80%")
    void listAlertsDetectsExpiringCommittedBehindAndCapNearLimit() {
        UUID cExpiringId = UUID.randomUUID();
        UUID cCapId = UUID.randomUUID();
        UUID cHealthyId = UUID.randomUUID();

        // 1) Sắp hết hạn sau 20 ngày + COMMITTED mới đạt 20%
        SupplierContract expiringBehind = SupplierContract.builder()
                .supplierContractId(cExpiringId)
                .contractCode("HD-EXP-01")
                .supplierId(supplierId)
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(TODAY.minusDays(70))
                .effectiveTo(TODAY.plusDays(20))
                .commitmentType(ContractCommitmentType.COMMITTED)
                .paymentType(ContractPaymentType.ON_DELIVERY)
                .currency("VND")
                .maxTotalAmount(new BigDecimal("10000000"))
                .build();
        expiringBehind.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantId)
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000"))
                .contractQty(new BigDecimal("10"))
                .build());

        // 2) Còn 90 ngày nhưng đã tiêu thụ 90% hạn mức tiền -> CAP_NEAR_LIMIT
        SupplierContract nearCap = SupplierContract.builder()
                .supplierContractId(cCapId)
                .contractCode("HD-CAP-02")
                .supplierId(supplierId)
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(TODAY.minusDays(10))
                .effectiveTo(TODAY.plusDays(90))
                .commitmentType(ContractCommitmentType.NONE)
                .paymentType(ContractPaymentType.NET_DAYS)
                .paymentDays(30)
                .currency("VND")
                .maxTotalAmount(new BigDecimal("10000000"))
                .build();
        nearCap.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantId)
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000"))
                .build());

        // 3) Còn 120 ngày, tiêu thụ 30% -> không có cảnh báo
        SupplierContract healthy = SupplierContract.builder()
                .supplierContractId(cHealthyId)
                .contractCode("HD-OK-03")
                .supplierId(supplierId)
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(TODAY.minusDays(10))
                .effectiveTo(TODAY.plusDays(120))
                .commitmentType(ContractCommitmentType.COMMITTED)
                .paymentType(ContractPaymentType.ON_DELIVERY)
                .currency("VND")
                .maxTotalAmount(new BigDecimal("10000000"))
                .build();
        healthy.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantId)
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .unitPrice(new BigDecimal("1000000"))
                .contractQty(new BigDecimal("10"))
                .build());

        PurchaseOrder poBehind = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-1")
                .supplierContractId(cExpiringId)
                .status(PurchaseOrderStatus.CONFIRMED)
                .build();
        poBehind.addItem(PurchaseOrderItem.builder()
                .variantId(variantId).quantityOrdered(new BigDecimal("2")).unitCost(new BigDecimal("1000000")).build());

        PurchaseOrder poCap = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-2")
                .supplierContractId(cCapId)
                .status(PurchaseOrderStatus.CONFIRMED)
                .build();
        poCap.addItem(PurchaseOrderItem.builder()
                .variantId(variantId).quantityOrdered(new BigDecimal("9")).unitCost(new BigDecimal("1000000")).build());

        when(contractRepository.findEffectiveContractsOnDate(null, TODAY))
                .thenReturn(List.of(expiringBehind, nearCap, healthy));
        when(supplierRepository.findAllById(any()))
                .thenReturn(List.of(Supplier.builder().supplierId(supplierId).supplierCode("NCC1").supplierName("Inax").build()));
        when(purchaseOrderRepository.findBySupplierContractIdIn(any()))
                .thenReturn(List.of(poBehind, poCap));

        List<SupplierContractAlertResponse> alerts = service.listAlerts();

        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(0).contractCode()).isEqualTo("HD-EXP-01");
        assertThat(alerts.get(0).alertTypes()).containsExactlyInAnyOrder(
                ContractAlertType.EXPIRING_SOON,
                ContractAlertType.COMMITTED_BEHIND);
        assertThat(alerts.get(1).contractCode()).isEqualTo("HD-CAP-02");
        assertThat(alerts.get(1).alertTypes()).containsExactly(ContractAlertType.CAP_NEAR_LIMIT);

        // Kiểm tra lọc theo alertType trên listContracts
        when(contractRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(expiringBehind, nearCap, healthy));
        var filtered = service.listContracts(SupplierContractFilterRequest.builder()
                .alertType(ContractAlertType.CAP_NEAR_LIMIT)
                .build());
        assertThat(filtered.getItems())
                .extracting(SupplierContractListItemResponse::contractCode)
                .containsExactly("HD-CAP-02");
    }
}
