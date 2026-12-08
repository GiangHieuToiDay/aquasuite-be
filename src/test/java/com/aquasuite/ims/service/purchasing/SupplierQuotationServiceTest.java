package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierQuotationRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierQuotationActionRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierQuotationRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationResponse;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationAttachment;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.entity.purchasing.SupplierVariantMapping;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.integration.storage.PrivateObjectStorageService;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationAttachmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.repository.purchasing.SupplierVariantMappingRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.purchasing.helper.SqCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.SupplierQuotationPoLockChecker;
import com.aquasuite.ims.service.purchasing.impl.SupplierQuotationServiceImpl;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupplierQuotationServiceTest {

    @Mock private SupplierQuotationRepository quotationRepository;
    @Mock private SupplierQuotationAttachmentRepository attachmentRepository;
    @Mock private SupplierVariantMappingRepository mappingRepository;
    @Mock private QuotationRequestRepository rfqRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private CatalogLookupService catalogApi;
    @Mock private IamQueryService iamApi;
    @Mock private QuotationRequestService rfqService;
    @Mock private SqCodeGenerator sqCodeGenerator;
    @Mock private PrivateObjectStorageService objectStorageService;
    @Mock private SupplierQuotationPoLockChecker poLockChecker;

    private SupplierQuotationServiceImpl service;

    private UUID supplierId;
    private UUID variantId;
    private UUID userId;
    private Supplier supplier;

    @BeforeEach
    void setUp() {
        service = new SupplierQuotationServiceImpl(
                quotationRepository,
                attachmentRepository,
                mappingRepository,
                rfqRepository,
                supplierRepository,
                catalogApi,
                iamApi,
                rfqService,
                sqCodeGenerator,
                objectStorageService,
                Optional.of(poLockChecker)
        );
        supplierId = UUID.randomUUID();
        variantId = UUID.randomUUID();
        userId = UUID.randomUUID();
        supplier = Supplier.builder()
                .supplierId(supplierId).supplierCode("SUP-01").supplierName("Inax VN").status(SupplierStatus.ACTIVE).build();

        lenient().when(iamApi.getCurrentUserId()).thenReturn(userId);
        lenient().when(iamApi.getUserById(userId)).thenReturn(UserSummaryDto.builder().id(userId).fullName("Accountant").build());
        lenient().when(poLockChecker.hasConfirmedOrLaterPo(any())).thenReturn(false);
    }

    @Test
    @DisplayName("priceIncludesVat = true nhưng thiếu vatRate -> ném SQ_VAT_RATE_REQUIRED")
    void createDraftRequiresVatRateWhenPriceIncludesVat() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(supplier));

        CreateSupplierQuotationRequest req = CreateSupplierQuotationRequest.builder()
                .supplierId(supplierId)
                .quotationDate(LocalDate.now())
                .priceIncludesVat(true)
                .vatRate(null)
                .items(List.of(CreateSupplierQuotationRequest.SupplierQuotationItemInput.builder()
                        .supplierItemName("Vòi A").uom("cái").unitPrice(BigDecimal.valueOf(100000)).build()))
                .build();

        AppException ex = assertThrows(AppException.class, () -> service.createDraft(req));
        assertEquals(PurchasingErrorCode.SQ_VAT_RATE_REQUIRED.getCode(), ex.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Kích hoạt ACTIVE bắt buộc có attachment, upsert mapping và chuyển RFQ -> QUOTED")
    void verifyAndActivateRequiresAttachmentAndUpdatesRfqAndMappings() {
        UUID sqId = UUID.randomUUID();
        UUID rfqId = UUID.randomUUID();
        SupplierQuotation sq = SupplierQuotation.builder()
                .supplierQuotationId(sqId)
                .quotationCode("SQ-202612-0001")
                .supplierId(supplierId)
                .rfqId(rfqId)
                .status(SupplierQuotationStatus.DRAFT)
                .quotationDate(LocalDate.now())
                .validUntil(LocalDate.now().plusDays(10))
                .priceIncludesVat(true)
                .vatRate(BigDecimal.TEN)
                .version(0)
                .createdBy(userId)
                .build();
        sq.addItem(SupplierQuotationItem.builder()
                .supplierQuotationItemId(UUID.randomUUID())
                .variantId(variantId)
                .supplierItemCode("NCC-BOX-01")
                .supplierItemName("Vòi thùng 10")
                .uom("thùng")
                .conversionFactor(BigDecimal.TEN)
                .minQty(BigDecimal.ONE)
                .unitPrice(new BigDecimal("11000000"))
                .build());

        when(quotationRepository.findById(sqId)).thenReturn(Optional.of(sq));
        // Chưa có file đính kèm -> SQ_ATTACHMENT_REQUIRED
        AppException noFileEx = assertThrows(AppException.class, () ->
                service.verifyAndActivate(sqId, SupplierQuotationActionRequest.builder().version(0).build()));
        assertEquals(PurchasingErrorCode.SQ_ATTACHMENT_REQUIRED.getCode(), noFileEx.getErrorCode().getCode());

        // Gắn file đính kèm -> kích hoạt thành công & chuyển RFQ sang QUOTED
        sq.addAttachment(SupplierQuotationAttachment.builder()
                .attachmentId(UUID.randomUUID())
                .objectKey("supplier-quotations/" + sqId + "/a.pdf")
                .fileName("baogia.pdf")
                .mimeType("application/pdf")
                .fileSize(1024L)
                .uploadedBy(userId)
                .build());
        when(mappingRepository.findBySupplierIdAndItemCodeNormalized(supplierId, "NCC-BOX-01")).thenReturn(Optional.empty());
        when(mappingRepository.save(any(SupplierVariantMapping.class))).thenAnswer(inv -> inv.getArgument(0));
        when(quotationRepository.save(any(SupplierQuotation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(supplier));
        when(catalogApi.getSkuSummaries(any())).thenReturn(Map.of(variantId, CatalogSkuSummaryDto.builder()
                .variantId(variantId).sku("SKU-1").productName("Vòi A").unit("cái").build()));

        SupplierQuotationResponse activated = service.verifyAndActivate(
                sqId, SupplierQuotationActionRequest.builder().version(0).build());

        assertEquals(SupplierQuotationStatus.ACTIVE, activated.status());
        // 11,000,000 / (10 * 1.1) = 1,000,000.0000
        assertEquals(0, new BigDecimal("1000000.0000").compareTo(activated.items().get(0).convertedPreVatUnitCost()));
        verify(rfqService).markQuotedIfSent(rfqId);
        verify(mappingRepository).save(any(SupplierVariantMapping.class));
    }

    @Test
    @DisplayName("Clone xóa trắng supplierQuoteNo để không đụng unique index và kiểm tra khóa PO + hết hạn động")
    void cloneResetsQuoteNoAndExpiredPreventsAcceptAndPoLockBlocksUpdate() {
        UUID sqId = UUID.randomUUID();
        SupplierQuotation activeExpired = SupplierQuotation.builder()
                .supplierQuotationId(sqId)
                .quotationCode("SQ-202612-0002")
                .supplierId(supplierId)
                .supplierQuoteNo("BG-NCC-2026-99")
                .status(SupplierQuotationStatus.ACTIVE)
                .quotationDate(LocalDate.now().minusDays(20))
                .validUntil(LocalDate.now().minusDays(1))
                .version(1)
                .createdBy(userId)
                .build();
        activeExpired.addItem(SupplierQuotationItem.builder()
                .supplierQuotationItemId(UUID.randomUUID())
                .variantId(variantId)
                .supplierItemName("Vòi A")
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .minQty(BigDecimal.ONE)
                .unitPrice(BigDecimal.valueOf(500000))
                .build());

        when(quotationRepository.findById(sqId)).thenReturn(Optional.of(activeExpired));
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(supplier));

        SupplierQuotationResponse detail = service.getDetail(sqId);
        assertTrue(detail.expired());

        AppException expiredEx = assertThrows(AppException.class, () ->
                service.acceptQuotation(sqId, SupplierQuotationActionRequest.builder().version(1).build()));
        assertEquals(PurchasingErrorCode.SQ_EXPIRED.getCode(), expiredEx.getErrorCode().getCode());

        // Clone -> bản DRAFT mới phải có supplierQuoteNo = null
        when(sqCodeGenerator.generateQuotationCode()).thenReturn("SQ-202612-0003");
        when(quotationRepository.save(any(SupplierQuotation.class))).thenAnswer(inv -> inv.getArgument(0));
        SupplierQuotationResponse cloned = service.cloneQuotation(sqId);
        assertEquals(SupplierQuotationStatus.DRAFT, cloned.status());
        assertNull(cloned.supplierQuoteNo());
        assertEquals(sqId, cloned.clonedFromId());
        assertThat(cloned.items()).hasSize(1);

        // Khóa sửa khi đã có PO CONFIRMED+
        when(poLockChecker.hasConfirmedOrLaterPo(sqId)).thenReturn(true);
        UpdateSupplierQuotationRequest updateReq = UpdateSupplierQuotationRequest.builder()
                .version(1)
                .quotationDate(LocalDate.now())
                .items(List.of(CreateSupplierQuotationRequest.SupplierQuotationItemInput.builder()
                        .supplierItemName("Vòi A").uom("cái").unitPrice(BigDecimal.TEN).build()))
                .build();
        AppException lockedEx = assertThrows(AppException.class, () -> service.updateDraft(sqId, updateReq));
        assertEquals(PurchasingErrorCode.SQ_LOCKED_BY_PO.getCode(), lockedEx.getErrorCode().getCode());
    }

    @Test
    @DisplayName("Nhân bản từ báo giá Đã chốt (ACCEPTED) tự động chuyển bản gốc sang ARCHIVED")
    void cloneFromAcceptedArchivesSourceAndCreatesDraft() {
        UUID sqId = UUID.randomUUID();
        SupplierQuotation accepted = SupplierQuotation.builder()
                .supplierQuotationId(sqId)
                .quotationCode("SQ-202612-0010")
                .supplierId(supplierId)
                .supplierQuoteNo("BG-NCC-2026-10")
                .status(SupplierQuotationStatus.ACCEPTED)
                .quotationDate(LocalDate.now().minusDays(2))
                .validUntil(LocalDate.now().plusDays(15))
                .version(2)
                .createdBy(userId)
                .build();
        accepted.addItem(SupplierQuotationItem.builder()
                .supplierQuotationItemId(UUID.randomUUID())
                .variantId(variantId)
                .supplierItemName("Chậu rửa TOTO")
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .minQty(BigDecimal.ONE)
                .unitPrice(BigDecimal.valueOf(1200000))
                .build());

        when(quotationRepository.findById(sqId)).thenReturn(Optional.of(accepted));
        when(sqCodeGenerator.generateQuotationCode()).thenReturn("SQ-202612-0011");
        when(quotationRepository.save(any(SupplierQuotation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(supplier));

        SupplierQuotationResponse cloned = service.cloneQuotation(sqId);

        assertEquals(SupplierQuotationStatus.DRAFT, cloned.status());
        assertEquals(sqId, cloned.clonedFromId());
        assertEquals(SupplierQuotationStatus.ARCHIVED, accepted.getStatus());
        assertThat(accepted.getArchiveReason()).contains("SQ-202612-0011");
        assertThat(accepted.getArchivedAt()).isNotNull();
    }
}
