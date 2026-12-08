package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.config.purchasing.PurchasingClockConfig;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateContractAmendmentRequest;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierContractRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierContractActionRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierContractRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractAmendmentResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractResponse;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractAmendment;
import com.aquasuite.ims.entity.purchasing.SupplierContractAttachment;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.ContractAmendmentField;
import com.aquasuite.ims.enums.purchasing.ContractAttachmentKind;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.integration.storage.PrivateObjectStorageService;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractAmendmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractAttachmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.repository.purchasing.SupplierVariantMappingRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.purchasing.helper.ContractCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.ContractEffectiveStatusResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractOverlapChecker;
import com.aquasuite.ims.service.purchasing.impl.SupplierContractServiceImpl;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupplierContractServiceTest {

    @Mock private SupplierContractRepository contractRepository;
    @Mock private SupplierContractAmendmentRepository amendmentRepository;
    @Mock private SupplierContractAttachmentRepository attachmentRepository;
    @Mock private SupplierVariantMappingRepository mappingRepository;
    @Mock private SupplierQuotationRepository quotationRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private CatalogLookupService catalogApi;
    @Mock private IamQueryService iamApi;
    @Mock private ContractCodeGenerator codeGenerator;
    @Mock private PrivateObjectStorageService objectStorageService;

    private ContractEffectiveStatusResolver effectiveStatusResolver;
    private ContractOverlapChecker overlapChecker;
    private SupplierContractServiceImpl service;

    private UUID supplierId;
    private UUID variantId;
    private UUID userId;
    private Supplier supplier;
    private CatalogSkuSummaryDto skuDto;
    private final Clock fixedClock = Clock.fixed(
            Instant.parse("2026-12-01T05:00:00Z"),
            PurchasingClockConfig.STORE_ZONE);

    @BeforeEach
    void setUp() {
        effectiveStatusResolver = new ContractEffectiveStatusResolver();
        overlapChecker = new ContractOverlapChecker(contractRepository);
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
                effectiveStatusResolver,
                overlapChecker,
                objectStorageService
        );
        service.setPurchasingClock(fixedClock);

        supplierId = UUID.randomUUID();
        variantId = UUID.randomUUID();
        userId = UUID.randomUUID();
        supplier = Supplier.builder()
                .supplierId(supplierId).supplierCode("SUP-01").supplierName("Toto VN")
                .status(SupplierStatus.ACTIVE).build();
        skuDto = CatalogSkuSummaryDto.builder()
                .variantId(variantId)
                .productId(UUID.randomUUID())
                .sku("SKU-TOTO-1")
                .variantName("Vòi chậu")
                .productName("Vòi chậu TOTO")
                .unit("cái")
                .status("ACTIVE")
                .build();

        lenient().when(iamApi.getCurrentUserId()).thenReturn(userId);
        lenient().when(iamApi.getUserById(userId))
                .thenReturn(UserSummaryDto.builder().id(userId).fullName("Owner").build());
        lenient().when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(supplier));
        lenient().when(catalogApi.getSkuSummaries(any())).thenReturn(Map.of(variantId, skuDto));
        lenient().when(contractRepository.save(any(SupplierContract.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Tạo nháp: chặn VAT thiếu thuế suất, NET_DAYS thiếu số ngày, ngày ngược chiều")
    void createDraftValidationRules() {
        CreateSupplierContractRequest missingVat = baseCreateRequest();
        missingVat.setPriceIncludesVat(true);
        missingVat.setVatRate(null);
        assertCode(PurchasingErrorCode.SC_VAT_RATE_REQUIRED, () -> service.createDraft(missingVat));

        CreateSupplierContractRequest missingPayDays = baseCreateRequest();
        missingPayDays.setPaymentType(ContractPaymentType.NET_DAYS);
        missingPayDays.setPaymentDays(null);
        assertCode(PurchasingErrorCode.SC_PAYMENT_TERMS_INVALID, () -> service.createDraft(missingPayDays));

        CreateSupplierContractRequest badDates = baseCreateRequest();
        badDates.setEffectiveTo(badDates.getEffectiveFrom().minusDays(1));
        assertCode(PurchasingErrorCode.SC_INVALID_DATE_RANGE, () -> service.createDraft(badDates));
    }

    @Test
    @DisplayName("Kích hoạt: chặn khi thiếu file ký, COMMITTED thiếu contractQty, hoặc đã hết hạn")
    void activateRejectsMissingFileMissingQtyOrExpired() {
        SupplierContract contract = buildDraftContract();
        when(contractRepository.findById(contract.getSupplierContractId())).thenReturn(Optional.of(contract));

        // 1. Thiếu file ký
        assertCode(PurchasingErrorCode.SC_ATTACHMENT_REQUIRED,
                () -> service.activate(contract.getSupplierContractId(),
                        SupplierContractActionRequest.builder().version(0).build()));

        // 2. Có file ký nhưng COMMITTED thiếu contractQty
        contract.addAttachment(SupplierContractAttachment.builder()
                .attachmentId(UUID.randomUUID())
                .kind(ContractAttachmentKind.CONTRACT)
                .objectKey("supplier-contracts/test.pdf")
                .fileName("hd.pdf")
                .mimeType("application/pdf")
                .fileSize(1024L)
                .uploadedBy(userId)
                .build());
        contract.setCommitmentType(ContractCommitmentType.COMMITTED);
        contract.getItems().get(0).setContractQty(null);
        assertCode(PurchasingErrorCode.SC_CONTRACT_QTY_REQUIRED,
                () -> service.activate(contract.getSupplierContractId(),
                        SupplierContractActionRequest.builder().version(0).build()));

        // 3. Hết hạn effectiveTo < 2026-12-01
        contract.getItems().get(0).setContractQty(new BigDecimal("100"));
        contract.setEffectiveTo(LocalDate.of(2026, 11, 30));
        assertCode(PurchasingErrorCode.SC_EXPIRED,
                () -> service.activate(contract.getSupplierContractId(),
                        SupplierContractActionRequest.builder().version(0).build()));
    }

    @Test
    @DisplayName("Kích hoạt: chặn chồng chéo 2 hợp đồng ACTIVE cùng NCC + SKU trong khoảng thời gian")
    void activateRejectsOverlappingActiveContractOnSameSku() {
        SupplierContract draft = buildDraftContractWithFile();
        SupplierContract otherActive = SupplierContract.builder()
                .supplierContractId(UUID.randomUUID())
                .contractCode("HD-202611-0001")
                .supplierId(supplierId)
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(LocalDate.of(2026, 11, 1))
                .effectiveTo(LocalDate.of(2027, 6, 30))
                .items(List.of(SupplierContractItem.builder()
                        .supplierContractItemId(UUID.randomUUID())
                        .variantId(variantId)
                        .uom("cái")
                        .conversionFactor(BigDecimal.ONE)
                        .unitPrice(new BigDecimal("900000"))
                        .build()))
                .build();

        when(contractRepository.findById(draft.getSupplierContractId())).thenReturn(Optional.of(draft));
        when(contractRepository.findOverlappingActiveContracts(
                eq(supplierId), eq(draft.getEffectiveFrom()), eq(draft.getEffectiveTo()),
                eq(draft.getSupplierContractId()), eq(null)))
                .thenReturn(List.of(otherActive));

        assertCode(PurchasingErrorCode.SC_OVERLAP_ACTIVE_CONTRACT,
                () -> service.activate(draft.getSupplierContractId(),
                        SupplierContractActionRequest.builder().version(0).build()));
        verify(contractRepository).lockAdvisoryGate("supplier-contract:" + supplierId);
    }

    @Test
    @DisplayName("Phiên bản mới & kích hoạt: xóa contractNo trên clone, kích hoạt tự ARCHIVE bản cũ")
    void newVersionAndSupersedeArchivesPrevious() {
        SupplierContract activeOld = buildDraftContractWithFile();
        activeOld.setStatus(SupplierContractStatus.ACTIVE);
        activeOld.setContractNo("HD-GOC-2026");

        when(contractRepository.findById(activeOld.getSupplierContractId())).thenReturn(Optional.of(activeOld));
        when(codeGenerator.generateContractCode()).thenReturn("HD-202612-0002");

        SupplierContractResponse clonedRes = service.createNewVersion(activeOld.getSupplierContractId());
        assertNull(clonedRes.contractNo());
        assertEquals(SupplierContractStatus.DRAFT, clonedRes.status());
        assertEquals(activeOld.getSupplierContractId(), clonedRes.previousContractId());

        // Dựng bản mới đã có file ký và kích hoạt -> bản cũ chuyển ARCHIVED
        SupplierContract v2 = buildDraftContractWithFile();
        v2.setSupplierContractId(clonedRes.supplierContractId());
        v2.setPreviousContractId(activeOld.getSupplierContractId());
        when(contractRepository.findById(v2.getSupplierContractId())).thenReturn(Optional.of(v2));
        when(contractRepository.findOverlappingActiveContracts(
                any(), any(), any(), any(), eq(activeOld.getSupplierContractId())))
                .thenReturn(List.of());

        SupplierContractResponse activated = service.activate(v2.getSupplierContractId(),
                SupplierContractActionRequest.builder()
                        .version(0)
                        .contractNo("HD-GOC-V2")
                        .signedDate(LocalDate.of(2026, 12, 1))
                        .build());
        assertEquals(SupplierContractStatus.ACTIVE, activated.status());
        assertEquals("HD-GOC-V2", activated.contractNo());
        assertEquals(SupplierContractStatus.ARCHIVED, activeOld.getStatus());
        assertEquals("SUPERSEDED", activeOld.getArchiveReason());
    }

    @Test
    @DisplayName("Phụ lục hợp đồng: chỉ cho phép kéo dài effectiveTo, ghi nhận log vào amendments")
    void createAmendmentExtendsDateAndLogsAudit() {
        SupplierContract active = buildDraftContractWithFile();
        active.setStatus(SupplierContractStatus.ACTIVE);
        when(contractRepository.findById(active.getSupplierContractId())).thenReturn(Optional.of(active));
        when(amendmentRepository.save(any(SupplierContractAmendment.class))).thenAnswer(inv -> inv.getArgument(0));

        // Không được rút ngắn ngày hết hạn
        assertCode(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                () -> service.createAmendment(active.getSupplierContractId(), CreateContractAmendmentRequest.builder()
                        .version(0)
                        .fieldName(ContractAmendmentField.EFFECTIVE_TO)
                        .newEffectiveTo(active.getEffectiveTo().minusDays(5))
                        .reason("Rút ngắn")
                        .build()));

        LocalDate extended = active.getEffectiveTo().plusMonths(3);
        SupplierContractAmendmentResponse res = service.createAmendment(
                active.getSupplierContractId(),
                CreateContractAmendmentRequest.builder()
                        .version(0)
                        .fieldName(ContractAmendmentField.EFFECTIVE_TO)
                        .newEffectiveTo(extended)
                        .reason("Gia hạn thêm 3 tháng")
                        .build());

        assertEquals(ContractAmendmentField.EFFECTIVE_TO, res.fieldName());
        assertEquals(extended.toString(), res.newValue());
        assertEquals(extended, active.getEffectiveTo());
    }

    @Test
    @DisplayName("Tạo hợp đồng từ báo giá ACCEPTED: copy dòng đã map và ghi nhận dòng chưa map vào skippedMessages")
    void createFromQuotationCopiesMappedAndSkipsUnmapped() {
        UUID sqId = UUID.randomUUID();
        SupplierQuotation sq = SupplierQuotation.builder()
                .supplierQuotationId(sqId)
                .quotationCode("SQ-202612-0001")
                .supplierId(supplierId)
                .status(SupplierQuotationStatus.ACCEPTED)
                .quotationDate(LocalDate.of(2026, 12, 1))
                .validUntil(LocalDate.of(2026, 12, 31))
                .currency("VND")
                .priceIncludesVat(true)
                .vatRate(new BigDecimal("10.00"))
                .items(List.of(
                        SupplierQuotationItem.builder()
                                .supplierQuotationItemId(UUID.randomUUID())
                                .variantId(variantId)
                                .supplierItemCode("NCC-01")
                                .supplierItemName("Vòi chậu")
                                .uom("thùng")
                                .conversionFactor(new BigDecimal("2.0000"))
                                .minQty(BigDecimal.ONE)
                                .unitPrice(new BigDecimal("2200000.0000"))
                                .build(),
                        SupplierQuotationItem.builder()
                                .supplierQuotationItemId(UUID.randomUUID())
                                .variantId(null)
                                .supplierItemName("Sản phẩm mới chưa map")
                                .uom("cái")
                                .conversionFactor(BigDecimal.ONE)
                                .minQty(BigDecimal.ONE)
                                .unitPrice(new BigDecimal("100000.0000"))
                                .build()))
                .build();

        when(quotationRepository.findById(sqId)).thenReturn(Optional.of(sq));
        when(codeGenerator.generateContractCode()).thenReturn("HD-202612-0005");

        SupplierContractResponse res = service.createFromQuotation(sqId);
        assertThat(res.items()).hasSize(1);
        assertEquals(new BigDecimal("1000000.0000"), res.items().get(0).convertedPreVatUnitCost());
        assertThat(res.skippedMessages()).hasSize(1);
    }

    @Test
    @DisplayName("Sửa nháp & version conflict & chấm dứt hợp đồng")
    void updateDraftVersionConflictAndTerminate() {
        SupplierContract active = buildDraftContractWithFile();
        active.setStatus(SupplierContractStatus.ACTIVE);
        when(contractRepository.findById(active.getSupplierContractId())).thenReturn(Optional.of(active));

        assertCode(PurchasingErrorCode.SC_NOT_DRAFT, () -> service.updateDraft(
                active.getSupplierContractId(),
                UpdateSupplierContractRequest.builder()
                        .version(0)
                        .effectiveFrom(active.getEffectiveFrom())
                        .effectiveTo(active.getEffectiveTo())
                        .commitmentType(ContractCommitmentType.NONE)
                        .paymentType(ContractPaymentType.ON_DELIVERY)
                        .items(baseCreateRequest().getItems())
                        .build()));

        assertCode(PurchasingErrorCode.SC_TERMINATE_REASON_REQUIRED, () -> service.terminate(
                active.getSupplierContractId(),
                SupplierContractActionRequest.builder().version(0).reason("   ").build()));

        SupplierContractResponse terminated = service.terminate(
                active.getSupplierContractId(),
                SupplierContractActionRequest.builder().version(0).reason("Ngừng hợp tác").build());
        assertEquals(SupplierContractStatus.TERMINATED, terminated.status());
    }

    @Test
    @DisplayName("Mỗi báo giá chỉ tạo 1 hợp đồng; kích hoạt đòi số HĐ & ngày ký; xóa/lưu trữ nháp hoạt động đúng")
    void singleContractPerQuotationSignatureRequiredAndDeleteOrArchiveDraft() {
        UUID sqId = UUID.randomUUID();
        SupplierQuotation sq = SupplierQuotation.builder()
                .supplierQuotationId(sqId)
                .quotationCode("SQ-202612-0099")
                .supplierId(supplierId)
                .status(SupplierQuotationStatus.ACCEPTED)
                .currency("VND")
                .build();
        SupplierContract existing = buildDraftContract();
        existing.setSourceQuotationId(sqId);
        when(quotationRepository.findById(sqId)).thenReturn(Optional.of(sq));
        when(contractRepository.findFirstBySourceQuotationIdAndStatusNotOrderByCreatedAtDesc(
                sqId, SupplierContractStatus.ARCHIVED)).thenReturn(Optional.of(existing));

        assertCode(PurchasingErrorCode.SC_QUOTATION_ALREADY_HAS_CONTRACT,
                () -> service.createFromQuotation(sqId));

        SupplierContract draftMissingSign = buildDraftContractWithFile();
        draftMissingSign.setContractNo(null);
        draftMissingSign.setSignedDate(null);
        when(contractRepository.findById(draftMissingSign.getSupplierContractId()))
                .thenReturn(Optional.of(draftMissingSign));
        assertCode(PurchasingErrorCode.SC_SIGNATURE_INFO_REQUIRED,
                () -> service.activate(draftMissingSign.getSupplierContractId(),
                        SupplierContractActionRequest.builder().version(0).build()));

        // Xóa nháp khi chưa dùng -> xóa hẳn & dọn file đính kèm
        service.deleteDraft(draftMissingSign.getSupplierContractId());
        verify(contractRepository).delete(draftMissingSign);
        verify(objectStorageService).delete("supplier-contracts/test.pdf");

        // Lưu trữ nháp -> chuyển ARCHIVED
        SupplierContract draftArchive = buildDraftContract();
        when(contractRepository.findById(draftArchive.getSupplierContractId()))
                .thenReturn(Optional.of(draftArchive));
        SupplierContractResponse archived = service.archiveDraft(
                draftArchive.getSupplierContractId(),
                SupplierContractActionRequest.builder().version(0).reason("Đổi NCC").build());
        assertEquals(SupplierContractStatus.ARCHIVED, archived.status());
    }

    private CreateSupplierContractRequest baseCreateRequest() {
        return CreateSupplierContractRequest.builder()
                .supplierId(supplierId)
                .effectiveFrom(LocalDate.of(2026, 12, 1))
                .effectiveTo(LocalDate.of(2027, 11, 30))
                .commitmentType(ContractCommitmentType.NONE)
                .paymentType(ContractPaymentType.NET_DAYS)
                .paymentDays(30)
                .currency("VND")
                .items(List.of(CreateSupplierContractRequest.ContractItemInput.builder()
                        .variantId(variantId)
                        .uom("cái")
                        .conversionFactor(BigDecimal.ONE)
                        .unitPrice(new BigDecimal("950000.0000"))
                        .build()))
                .build();
    }

    private SupplierContract buildDraftContract() {
        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(UUID.randomUUID())
                .contractCode("HD-202612-0001")
                .contractNo("HD-TEST-001")
                .signedDate(LocalDate.of(2026, 12, 1))
                .supplierId(supplierId)
                .status(SupplierContractStatus.DRAFT)
                .effectiveFrom(LocalDate.of(2026, 12, 1))
                .effectiveTo(LocalDate.of(2027, 11, 30))
                .commitmentType(ContractCommitmentType.NONE)
                .paymentType(ContractPaymentType.NET_DAYS)
                .paymentDays(30)
                .currency("VND")
                .version(0)
                .createdBy(userId)
                .build();
        contract.addItem(SupplierContractItem.builder()
                .supplierContractItemId(UUID.randomUUID())
                .variantId(variantId)
                .supplierItemCode("TOTO-01")
                .uom("cái")
                .conversionFactor(BigDecimal.ONE)
                .unitPrice(new BigDecimal("950000.0000"))
                .sortOrder(0)
                .build());
        return contract;
    }

    private SupplierContract buildDraftContractWithFile() {
        SupplierContract contract = buildDraftContract();
        contract.addAttachment(SupplierContractAttachment.builder()
                .attachmentId(UUID.randomUUID())
                .kind(ContractAttachmentKind.CONTRACT)
                .objectKey("supplier-contracts/test.pdf")
                .fileName("hd-ky.pdf")
                .mimeType("application/pdf")
                .fileSize(2048L)
                .uploadedBy(userId)
                .build());
        return contract;
    }

    private static void assertCode(PurchasingErrorCode expected, org.junit.jupiter.api.function.Executable call) {
        AppException ex = assertThrows(AppException.class, call);
        assertEquals(expected, ex.getErrorCode());
    }
}
