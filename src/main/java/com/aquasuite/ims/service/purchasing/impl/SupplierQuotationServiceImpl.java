package com.aquasuite.ims.service.purchasing.impl;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierQuotationRequest;
import com.aquasuite.ims.dto.purchasing.request.MapSupplierQuotationVariantRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierQuotationActionRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierQuotationFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierQuotationRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationExcelPreviewResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierVariantMappingResponse;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.QuotationRequest;
import com.aquasuite.ims.entity.purchasing.QuotationRequestItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationAttachment;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.entity.purchasing.SupplierVariantMapping;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.integration.storage.ContentTypeMagicDetector;
import com.aquasuite.ims.integration.storage.PrivateObjectStorageService;
import com.aquasuite.ims.integration.storage.StorageException;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationAttachmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.repository.purchasing.SupplierVariantMappingRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.purchasing.QuotationRequestService;
import com.aquasuite.ims.service.purchasing.SupplierQuotationService;
import com.aquasuite.ims.service.purchasing.helper.ExcelPreviewParser;
import com.aquasuite.ims.service.purchasing.helper.SqCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.SupplierQuotationPoLockChecker;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierQuotationServiceImpl implements SupplierQuotationService {

    private static final long MAX_ATTACHMENT_SIZE = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_ATTACHMENT_MIMES = Set.of(
            ContentTypeMagicDetector.MIME_PNG,
            ContentTypeMagicDetector.MIME_JPEG,
            ContentTypeMagicDetector.MIME_WEBP,
            ContentTypeMagicDetector.MIME_PDF,
            ContentTypeMagicDetector.MIME_XLS,
            ContentTypeMagicDetector.MIME_XLSX
    );

    private final SupplierQuotationRepository quotationRepository;
    private final SupplierQuotationAttachmentRepository attachmentRepository;
    private final SupplierVariantMappingRepository mappingRepository;
    private final QuotationRequestRepository rfqRepository;
    private final SupplierRepository supplierRepository;
    private final CatalogLookupService catalogApi;
    private final IamQueryService iamApi;
    private final QuotationRequestService rfqService;
    private final SqCodeGenerator sqCodeGenerator;
    private final PrivateObjectStorageService objectStorageService;
    private final Optional<SupplierQuotationPoLockChecker> poLockChecker;
    private Clock purchasingClock = Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));
    private SupplierContractRepository contractRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setContractRepository(SupplierContractRepository contractRepository) {
        this.contractRepository = contractRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPurchasingClock(
            @org.springframework.beans.factory.annotation.Qualifier("purchasingClock") Clock purchasingClock) {
        if (purchasingClock != null) {
            this.purchasingClock = purchasingClock;
        }
    }

    @Override
    @Transactional
    public SupplierQuotationResponse createDraft(CreateSupplierQuotationRequest request) {
        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, request.getSupplierId()));
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        validateHeaderRules(
                supplier.getSupplierId(),
                null,
                request.getSupplierQuoteNo(),
                request.getQuotationDate(),
                request.getValidUntil(),
                request.isPriceIncludesVat(),
                request.getVatRate());

        QuotationRequest linkedRfq = resolveAndValidateRfq(request.getRfqId(), supplier.getSupplierId());
        UUID actorId = iamApi.getCurrentUserId();

        SupplierQuotation entity = SupplierQuotation.builder()
                .supplierQuotationId(UUID.randomUUID())
                .quotationCode(sqCodeGenerator.generateQuotationCode())
                .supplierId(supplier.getSupplierId())
                .rfqId(linkedRfq != null ? linkedRfq.getRfqId() : null)
                .supplierQuoteNo(normalizeBlank(request.getSupplierQuoteNo()))
                .status(SupplierQuotationStatus.DRAFT)
                .quotationDate(request.getQuotationDate())
                .validUntil(request.getValidUntil())
                .currency(normalizeCurrency(request.getCurrency()))
                .priceIncludesVat(request.isPriceIncludesVat())
                .vatRate(request.getVatRate())
                .paymentTerms(normalizeBlank(request.getPaymentTerms()))
                .leadTimeDays(request.getLeadTimeDays())
                .deliveryTerms(normalizeBlank(request.getDeliveryTerms()))
                .note(normalizeBlank(request.getNote()))
                .createdBy(actorId != null ? actorId : UUID.randomUUID())
                .build();

        populateItems(entity, request.getItems(), linkedRfq);
        SupplierQuotation saved = quotationRepository.save(entity);
        return toDetailResponse(saved, supplier, linkedRfq);
    }

    @Override
    @Transactional
    public SupplierQuotationResponse updateDraft(UUID id, UpdateSupplierQuotationRequest request) {
        SupplierQuotation entity = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));

        assertVersionMatches(entity, request.getVersion());
        assertEditable(entity);

        Supplier supplier = supplierRepository.findById(entity.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, entity.getSupplierId()));

        validateHeaderRules(
                entity.getSupplierId(),
                entity.getSupplierQuotationId(),
                request.getSupplierQuoteNo(),
                request.getQuotationDate(),
                request.getValidUntil(),
                request.isPriceIncludesVat(),
                request.getVatRate());

        QuotationRequest linkedRfq = resolveAndValidateRfq(request.getRfqId(), entity.getSupplierId());

        entity.setRfqId(linkedRfq != null ? linkedRfq.getRfqId() : null);
        entity.setSupplierQuoteNo(normalizeBlank(request.getSupplierQuoteNo()));
        entity.setQuotationDate(request.getQuotationDate());
        entity.setValidUntil(request.getValidUntil());
        entity.setCurrency(normalizeCurrency(request.getCurrency()));
        entity.setPriceIncludesVat(request.isPriceIncludesVat());
        entity.setVatRate(request.getVatRate());
        entity.setPaymentTerms(normalizeBlank(request.getPaymentTerms()));
        entity.setLeadTimeDays(request.getLeadTimeDays());
        entity.setDeliveryTerms(normalizeBlank(request.getDeliveryTerms()));
        entity.setNote(normalizeBlank(request.getNote()));

        entity.clearItems();
        quotationRepository.flush();
        populateItems(entity, request.getItems(), linkedRfq);

        SupplierQuotation saved = quotationRepository.save(entity);
        return toDetailResponse(saved, supplier, linkedRfq);
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierQuotationResponse getDetail(UUID id) {
        SupplierQuotation entity = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));
        Supplier supplier = supplierRepository.findById(entity.getSupplierId()).orElse(null);
        QuotationRequest rfq = entity.getRfqId() != null
                ? rfqRepository.findById(entity.getRfqId()).orElse(null)
                : null;
        return toDetailResponse(entity, supplier, rfq);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<SupplierQuotationListItemResponse> listQuotations(SupplierQuotationFilterRequest filter) {
        int page = filter != null ? Math.max(0, filter.getPage()) : 0;
        int size = (filter != null && filter.getSize() > 0) ? Math.min(filter.getSize(), 100) : 20;
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<SupplierQuotation> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null && filter.getSupplierId() != null) {
                predicates.add(cb.equal(root.get("supplierId"), filter.getSupplierId()));
            }
            if (filter != null && filter.getRfqId() != null) {
                predicates.add(cb.equal(root.get("rfqId"), filter.getRfqId()));
            }
            if (filter != null && filter.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), filter.getStatus()));
            }
            if (filter != null && Boolean.TRUE.equals(filter.getExpiredOnly())) {
                predicates.add(cb.lessThan(root.get("validUntil"), LocalDate.now(purchasingClock)));
                predicates.add(root.get("status").in(SupplierQuotationStatus.ACTIVE, SupplierQuotationStatus.ACCEPTED));
            }
            if (filter != null && filter.getSearch() != null && !filter.getSearch().isBlank()) {
                String pattern = "%" + filter.getSearch().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("quotationCode")), pattern),
                        cb.like(cb.lower(root.get("supplierQuoteNo")), pattern)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<SupplierQuotation> pageData = quotationRepository.findAll(spec, pageable);
        Set<UUID> supplierIds = pageData.getContent().stream().map(SupplierQuotation::getSupplierId).collect(Collectors.toSet());
        Map<UUID, Supplier> supplierMap = supplierIds.isEmpty()
                ? Collections.emptyMap()
                : supplierRepository.findAllById(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity()));

        Set<UUID> rfqIds = pageData.getContent().stream()
                .map(SupplierQuotation::getRfqId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> rfqCodes = rfqIds.isEmpty()
                ? Collections.emptyMap()
                : rfqRepository.findAllById(rfqIds).stream()
                        .collect(Collectors.toMap(QuotationRequest::getRfqId, QuotationRequest::getRfqCode));

        return PageResponse.from(pageData, sq -> {
            Supplier sup = supplierMap.get(sq.getSupplierId());
            return SupplierQuotationListItemResponse.builder()
                    .supplierQuotationId(sq.getSupplierQuotationId())
                    .quotationCode(sq.getQuotationCode())
                    .supplierId(sq.getSupplierId())
                    .supplierCode(sup != null ? sup.getSupplierCode() : null)
                    .supplierName(sup != null ? sup.getSupplierName() : null)
                    .rfqId(sq.getRfqId())
                    .rfqCode(sq.getRfqId() != null ? rfqCodes.get(sq.getRfqId()) : null)
                    .supplierQuoteNo(sq.getSupplierQuoteNo())
                    .status(sq.getStatus())
                    .expired(isExpired(sq))
                    .lockedByPo(isLockedByPo(sq.getSupplierQuotationId()))
                    .quotationDate(sq.getQuotationDate())
                    .validUntil(sq.getValidUntil())
                    .itemCount(sq.getItems().size())
                    .attachmentCount(sq.getAttachments().size())
                    .priceIncludesVat(sq.isPriceIncludesVat())
                    .createdAt(sq.getCreatedAt())
                    .updatedAt(sq.getUpdatedAt())
                    .build();
        });
    }

    @Override
    @Transactional
    public SupplierQuotationResponse.SupplierQuotationAttachmentResponse uploadAttachment(UUID id, MultipartFile file) {
        SupplierQuotation sq = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));
        assertEditable(sq);

        StorageUploadPolicy policy = new StorageUploadPolicy(
                "supplier-quotations/" + id,
                MAX_ATTACHMENT_SIZE,
                ALLOWED_ATTACHMENT_MIMES,
                true
        );

        StorageUploadPolicy.UploadResult uploaded;
        try {
            uploaded = objectStorageService.upload(policy, file);
        } catch (StorageException ex) {
            throw switch (ex.getReason()) {
                case TOO_LARGE -> new AppException(PurchasingErrorCode.SQ_ATTACHMENT_TOO_LARGE, ex.getMessage());
                case STORAGE_UNAVAILABLE -> new AppException(PurchasingErrorCode.SQ_STORAGE_UNAVAILABLE, ex.getMessage());
                default -> new AppException(PurchasingErrorCode.SQ_INVALID_ATTACHMENT, ex.getMessage());
            };
        }

        UUID actorId = iamApi.getCurrentUserId();
        SupplierQuotationAttachment attachment = SupplierQuotationAttachment.builder()
                .attachmentId(UUID.randomUUID())
                .supplierQuotation(sq)
                .objectKey(uploaded.objectKey())
                .fileName(uploaded.sanitizedFileName())
                .mimeType(uploaded.mimeType())
                .fileSize(uploaded.fileSize())
                .uploadedBy(actorId != null ? actorId : UUID.randomUUID())
                .uploadedAt(OffsetDateTime.now())
                .build();

        SupplierQuotationAttachment saved = attachmentRepository.save(attachment);
        sq.getAttachments().add(saved);

        String uploaderName = resolveUserName(saved.getUploadedBy(), new HashMap<>());
        return SupplierQuotationResponse.SupplierQuotationAttachmentResponse.builder()
                .attachmentId(saved.getAttachmentId())
                .fileName(saved.getFileName())
                .mimeType(saved.getMimeType())
                .fileSize(saved.getFileSize())
                .uploadedBy(saved.getUploadedBy())
                .uploadedByName(uploaderName)
                .uploadedAt(saved.getUploadedAt())
                .build();
    }

    @Override
    @Transactional
    public void deleteAttachment(UUID id, UUID attachmentId) {
        SupplierQuotation sq = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));
        assertEditable(sq);

        SupplierQuotationAttachment attachment = attachmentRepository
                .findByAttachmentIdAndSupplierQuotationSupplierQuotationId(attachmentId, id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_ATTACHMENT_NOT_FOUND, attachmentId));

        String objectKey = attachment.getObjectKey();
        sq.getAttachments().removeIf(a -> a.getAttachmentId().equals(attachmentId));
        attachmentRepository.delete(attachment);

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    objectStorageService.delete(objectKey);
                }
            });
        } else {
            objectStorageService.delete(objectKey);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public StorageUploadPolicy.StoredObject downloadAttachment(UUID id, UUID attachmentId) {
        SupplierQuotationAttachment attachment = attachmentRepository
                .findByAttachmentIdAndSupplierQuotationSupplierQuotationId(attachmentId, id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_ATTACHMENT_NOT_FOUND, attachmentId));
        try {
            StorageUploadPolicy.StoredObject stored = objectStorageService.read(attachment.getObjectKey());
            return new StorageUploadPolicy.StoredObject(
                    stored.content(),
                    attachment.getMimeType(),
                    attachment.getFileName()
            );
        } catch (StorageException ex) {
            if (ex.getReason() == StorageException.FailureReason.STORAGE_UNAVAILABLE) {
                throw new AppException(PurchasingErrorCode.SQ_STORAGE_UNAVAILABLE);
            }
            throw new AppException(PurchasingErrorCode.SQ_ATTACHMENT_NOT_FOUND, attachmentId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierQuotationExcelPreviewResponse previewExcelAttachment(UUID id, UUID attachmentId) {
        SupplierQuotationAttachment attachment = attachmentRepository
                .findByAttachmentIdAndSupplierQuotationSupplierQuotationId(attachmentId, id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_ATTACHMENT_NOT_FOUND, attachmentId));

        if (!ExcelPreviewParser.isExcelAttachment(attachment.getMimeType(), attachment.getFileName())) {
            throw new AppException(PurchasingErrorCode.SQ_INVALID_ATTACHMENT);
        }

        try {
            StorageUploadPolicy.StoredObject stored = objectStorageService.read(attachment.getObjectKey());
            return ExcelPreviewParser.parse(stored.content(), attachment.getAttachmentId(), attachment.getFileName());
        } catch (StorageException ex) {
            if (ex.getReason() == StorageException.FailureReason.STORAGE_UNAVAILABLE) {
                throw new AppException(PurchasingErrorCode.SQ_STORAGE_UNAVAILABLE);
            }
            throw new AppException(PurchasingErrorCode.SQ_ATTACHMENT_NOT_FOUND, attachmentId);
        }
    }

    @Override
    @Transactional
    public SupplierQuotationResponse verifyAndActivate(UUID id, SupplierQuotationActionRequest request) {
        SupplierQuotation sq = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));
        if (request != null && request.getVersion() != null) {
            assertVersionMatches(sq, request.getVersion());
        }
        if (sq.getStatus() != SupplierQuotationStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SQ_INVALID_STATUS_TRANSITION);
        }
        if (sq.getAttachments() == null || sq.getAttachments().isEmpty()) {
            throw new AppException(PurchasingErrorCode.SQ_ATTACHMENT_REQUIRED);
        }
        if (sq.getItems() == null || sq.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.SQ_EMPTY_ITEMS);
        }
        if (sq.getValidUntil() != null && sq.getValidUntil().isBefore(LocalDate.now(purchasingClock))) {
            throw new AppException(PurchasingErrorCode.SQ_EXPIRED);
        }
        if (sq.isPriceIncludesVat() && sq.getVatRate() == null) {
            throw new AppException(PurchasingErrorCode.SQ_VAT_RATE_REQUIRED);
        }

        UUID actorId = iamApi.getCurrentUserId();
        sq.setStatus(SupplierQuotationStatus.ACTIVE);
        sq.setVerifiedBy(actorId != null ? actorId : UUID.randomUUID());
        sq.setVerifiedAt(OffsetDateTime.now());

        upsertVariantMappings(sq);
        if (sq.getRfqId() != null) {
            rfqService.markQuotedIfSent(sq.getRfqId());
        }

        SupplierQuotation saved = quotationRepository.save(sq);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        QuotationRequest rfq = saved.getRfqId() != null
                ? rfqRepository.findById(saved.getRfqId()).orElse(null)
                : null;
        return toDetailResponse(saved, supplier, rfq);
    }

    @Override
    @Transactional
    public SupplierQuotationResponse acceptQuotation(UUID id, SupplierQuotationActionRequest request) {
        SupplierQuotation sq = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));
        if (request != null && request.getVersion() != null) {
            assertVersionMatches(sq, request.getVersion());
        }
        if (sq.getStatus() != SupplierQuotationStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SQ_INVALID_STATUS_TRANSITION);
        }
        if (sq.getValidUntil() != null && sq.getValidUntil().isBefore(LocalDate.now(purchasingClock))) {
            throw new AppException(PurchasingErrorCode.SQ_EXPIRED);
        }

        UUID actorId = iamApi.getCurrentUserId();
        sq.setStatus(SupplierQuotationStatus.ACCEPTED);
        sq.setAcceptedBy(actorId != null ? actorId : UUID.randomUUID());
        sq.setAcceptedAt(OffsetDateTime.now());

        SupplierQuotation saved = quotationRepository.save(sq);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        QuotationRequest rfq = saved.getRfqId() != null
                ? rfqRepository.findById(saved.getRfqId()).orElse(null)
                : null;
        return toDetailResponse(saved, supplier, rfq);
    }

    @Override
    @Transactional
    public SupplierQuotationResponse archiveQuotation(UUID id, SupplierQuotationActionRequest request) {
        SupplierQuotation sq = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));
        if (request != null && request.getVersion() != null) {
            assertVersionMatches(sq, request.getVersion());
        }
        if (sq.getStatus() == SupplierQuotationStatus.ARCHIVED) {
            throw new AppException(PurchasingErrorCode.SQ_INVALID_STATUS_TRANSITION);
        }

        UUID actorId = iamApi.getCurrentUserId();
        sq.setStatus(SupplierQuotationStatus.ARCHIVED);
        sq.setArchivedBy(actorId != null ? actorId : UUID.randomUUID());
        sq.setArchivedAt(OffsetDateTime.now());
        if (request != null && request.getReason() != null && !request.getReason().isBlank()) {
            sq.setArchiveReason(request.getReason().trim());
        }

        SupplierQuotation saved = quotationRepository.save(sq);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        QuotationRequest rfq = saved.getRfqId() != null
                ? rfqRepository.findById(saved.getRfqId()).orElse(null)
                : null;
        return toDetailResponse(saved, supplier, rfq);
    }

    @Override
    @Transactional
    public SupplierQuotationResponse cloneQuotation(UUID id) {
        SupplierQuotation source = quotationRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, id));

        UUID actorId = iamApi.getCurrentUserId();
        SupplierQuotation clone = SupplierQuotation.builder()
                .supplierQuotationId(UUID.randomUUID())
                .quotationCode(sqCodeGenerator.generateQuotationCode())
                .supplierId(source.getSupplierId())
                .rfqId(source.getRfqId())
                .supplierQuoteNo(null) // QUAN TRỌNG: luôn xóa trắng để không đụng uq_sq_supplier_quote_no
                .status(SupplierQuotationStatus.DRAFT)
                .quotationDate(LocalDate.now(purchasingClock))
                .validUntil(null)
                .currency(source.getCurrency())
                .priceIncludesVat(source.isPriceIncludesVat())
                .vatRate(source.getVatRate())
                .paymentTerms(source.getPaymentTerms())
                .leadTimeDays(source.getLeadTimeDays())
                .deliveryTerms(source.getDeliveryTerms())
                .note(source.getNote())
                .clonedFromId(source.getSupplierQuotationId())
                .createdBy(actorId != null ? actorId : UUID.randomUUID())
                .build();

        for (SupplierQuotationItem srcItem : source.getItems()) {
            clone.addItem(SupplierQuotationItem.builder()
                    .supplierQuotationItemId(UUID.randomUUID())
                    .rfqItemId(srcItem.getRfqItemId())
                    .variantId(srcItem.getVariantId())
                    .supplierItemCode(srcItem.getSupplierItemCode())
                    .supplierItemName(srcItem.getSupplierItemName())
                    .uom(srcItem.getUom())
                    .conversionFactor(srcItem.getConversionFactor())
                    .minQty(srcItem.getMinQty())
                    .unitPrice(srcItem.getUnitPrice())
                    .leadTimeDays(srcItem.getLeadTimeDays())
                    .note(srcItem.getNote())
                    .sortOrder(srcItem.getSortOrder())
                    .build());
        }

        SupplierQuotation saved = quotationRepository.save(clone);
        if (source.getStatus() == SupplierQuotationStatus.ACCEPTED) {
            source.setStatus(SupplierQuotationStatus.ARCHIVED);
            source.setArchivedBy(actorId != null ? actorId : UUID.randomUUID());
            source.setArchivedAt(OffsetDateTime.now());
            source.setArchiveReason("Nhân bản thương lượng lại sang " + clone.getQuotationCode());
            quotationRepository.save(source);
        }
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        QuotationRequest rfq = saved.getRfqId() != null
                ? rfqRepository.findById(saved.getRfqId()).orElse(null)
                : null;
        return toDetailResponse(saved, supplier, rfq);
    }

    @Override
    @Transactional
    public SupplierQuotationResponse mapItemVariant(
            UUID quotationId,
            UUID itemId,
            MapSupplierQuotationVariantRequest request) {
        SupplierQuotation sq = quotationRepository.findById(quotationId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, quotationId));
        if (request.getVersion() != null) {
            assertVersionMatches(sq, request.getVersion());
        }
        assertEditable(sq);

        CatalogSkuSummaryDto sku = catalogApi.getSkuSummary(request.getVariantId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SKU_NOT_FOUND, request.getVariantId()));

        SupplierQuotationItem target = sq.getItems().stream()
                .filter(it -> it.getSupplierQuotationItemId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, itemId));

        // Đảm bảo không trùng (variantId, minQty) với các dòng khác trong cùng báo giá
        for (SupplierQuotationItem other : sq.getItems()) {
            if (!other.getSupplierQuotationItemId().equals(itemId)
                    && Objects.equals(other.getVariantId(), sku.variantId())
                    && other.getMinQty() != null
                    && target.getMinQty() != null
                    && other.getMinQty().compareTo(target.getMinQty()) == 0) {
                throw new AppException(PurchasingErrorCode.SQ_DUPLICATE_VARIANT_MIN_QTY);
            }
        }

        target.setVariantId(sku.variantId());
        if (target.getSupplierItemCode() != null && !target.getSupplierItemCode().isBlank()) {
            upsertMapping(sq.getSupplierId(), target);
        }

        SupplierQuotation saved = quotationRepository.save(sq);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        QuotationRequest rfq = saved.getRfqId() != null
                ? rfqRepository.findById(saved.getRfqId()).orElse(null)
                : null;
        return toDetailResponse(saved, supplier, rfq);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierVariantMappingResponse> listVariantMappings(UUID supplierId) {
        List<SupplierVariantMapping> mappings = mappingRepository.findBySupplierIdOrderByUpdatedAtDesc(supplierId);
        if (mappings.isEmpty()) {
            return Collections.emptyList();
        }
        Set<UUID> variantIds = mappings.stream().map(SupplierVariantMapping::getVariantId).collect(Collectors.toSet());
        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);
        return mappings.stream()
                .map(m -> {
                    CatalogSkuSummaryDto sku = skuMap.get(m.getVariantId());
                    return SupplierVariantMappingResponse.builder()
                            .mappingId(m.getMappingId())
                            .supplierId(m.getSupplierId())
                            .variantId(m.getVariantId())
                            .internalSku(sku != null ? sku.sku() : null)
                            .internalProductName(sku != null
                                    ? (sku.productName() != null ? sku.productName() : sku.variantName())
                                    : null)
                            .internalUnit(sku != null ? sku.unit() : null)
                            .supplierItemCode(m.getSupplierItemCode())
                            .supplierItemName(m.getSupplierItemName())
                            .supplierUom(m.getSupplierUom())
                            .conversionFactor(m.getConversionFactor())
                            .updatedAt(m.getUpdatedAt())
                            .build();
                })
                .toList();
    }

    private void upsertVariantMappings(SupplierQuotation sq) {
        for (SupplierQuotationItem item : sq.getItems()) {
            if (item.getVariantId() != null
                    && item.getSupplierItemCode() != null
                    && !item.getSupplierItemCode().isBlank()) {
                upsertMapping(sq.getSupplierId(), item);
            }
        }
    }

    private void upsertMapping(UUID supplierId, SupplierQuotationItem item) {
        String code = item.getSupplierItemCode().trim();
        SupplierVariantMapping mapping = mappingRepository
                .findBySupplierIdAndItemCodeNormalized(supplierId, code)
                .orElseGet(() -> SupplierVariantMapping.builder()
                        .mappingId(UUID.randomUUID())
                        .supplierId(supplierId)
                        .supplierItemCode(code)
                        .build());
        mapping.setVariantId(item.getVariantId());
        mapping.setSupplierItemName(item.getSupplierItemName());
        mapping.setSupplierUom(item.getUom());
        mapping.setConversionFactor(item.getConversionFactor());
        mappingRepository.save(mapping);
    }

    private void validateHeaderRules(
            UUID supplierId,
            UUID excludeQuotationId,
            String supplierQuoteNo,
            LocalDate quotationDate,
            LocalDate validUntil,
            boolean priceIncludesVat,
            BigDecimal vatRate) {
        if (validUntil != null && quotationDate != null && validUntil.isBefore(quotationDate)) {
            throw new AppException(PurchasingErrorCode.SQ_INVALID_DATES);
        }
        if (priceIncludesVat && vatRate == null) {
            throw new AppException(PurchasingErrorCode.SQ_VAT_RATE_REQUIRED);
        }
        String normalizedQuoteNo = normalizeBlank(supplierQuoteNo);
        if (normalizedQuoteNo != null
                && quotationRepository.existsActiveSupplierQuoteNo(supplierId, normalizedQuoteNo, excludeQuotationId)) {
            throw new AppException(PurchasingErrorCode.SQ_DUPLICATE_QUOTE_NO);
        }
    }

    private QuotationRequest resolveAndValidateRfq(UUID rfqId, UUID supplierId) {
        if (rfqId == null) {
            return null;
        }
        QuotationRequest rfq = rfqRepository.findById(rfqId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.RFQ_NOT_FOUND, rfqId));
        if (!Objects.equals(rfq.getSupplierId(), supplierId)) {
            throw new AppException(PurchasingErrorCode.RFQ_INVALID_STATUS_TRANSITION);
        }
        return rfq;
    }

    private void populateItems(
            SupplierQuotation sq,
            List<CreateSupplierQuotationRequest.SupplierQuotationItemInput> inputs,
            QuotationRequest linkedRfq) {
        if (inputs == null || inputs.isEmpty()) {
            throw new AppException(PurchasingErrorCode.SQ_EMPTY_ITEMS);
        }

        Set<UUID> validRfqItemIds = linkedRfq == null
                ? Collections.emptySet()
                : linkedRfq.getItems().stream()
                        .map(QuotationRequestItem::getRfqItemId)
                        .collect(Collectors.toSet());

        Set<UUID> variantIds = inputs.stream()
                .map(CreateSupplierQuotationRequest.SupplierQuotationItemInput::getVariantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, CatalogSkuSummaryDto> skuMap = variantIds.isEmpty()
                ? Collections.emptyMap()
                : catalogApi.getSkuSummaries(variantIds);

        Set<String> seenVariantMinQty = new HashSet<>();
        int sortOrder = 0;

        for (CreateSupplierQuotationRequest.SupplierQuotationItemInput input : inputs) {
            if (input.getVariantId() != null && !skuMap.containsKey(input.getVariantId())) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, input.getVariantId());
            }
            if (input.getRfqItemId() != null && linkedRfq != null && !validRfqItemIds.contains(input.getRfqItemId())) {
                throw new AppException(PurchasingErrorCode.RFQ_INVALID_STATUS_TRANSITION);
            }

            BigDecimal minQty = input.getMinQty() != null ? input.getMinQty() : BigDecimal.ONE;
            if (input.getVariantId() != null) {
                String dedupKey = input.getVariantId() + "::" + minQty.stripTrailingZeros().toPlainString();
                if (!seenVariantMinQty.add(dedupKey)) {
                    throw new AppException(PurchasingErrorCode.SQ_DUPLICATE_VARIANT_MIN_QTY);
                }
            }

            sq.addItem(SupplierQuotationItem.builder()
                    .supplierQuotationItemId(UUID.randomUUID())
                    .rfqItemId(input.getRfqItemId())
                    .variantId(input.getVariantId())
                    .supplierItemCode(normalizeBlank(input.getSupplierItemCode()))
                    .supplierItemName(input.getSupplierItemName().trim())
                    .uom(input.getUom().trim())
                    .conversionFactor(input.getConversionFactor() != null ? input.getConversionFactor() : BigDecimal.ONE)
                    .minQty(minQty)
                    .unitPrice(input.getUnitPrice())
                    .leadTimeDays(input.getLeadTimeDays())
                    .note(normalizeBlank(input.getNote()))
                    .sortOrder(sortOrder++)
                    .build());
        }
    }

    private void assertVersionMatches(SupplierQuotation sq, Integer requestVersion) {
        if (!Objects.equals(sq.getVersion(), requestVersion)) {
            throw new AppException(PurchasingErrorCode.SQ_OPTIMISTIC_LOCK);
        }
    }

    private void assertEditable(SupplierQuotation sq) {
        if (isLockedByPo(sq.getSupplierQuotationId())) {
            throw new AppException(PurchasingErrorCode.SQ_LOCKED_BY_PO);
        }
        if (sq.getStatus() != SupplierQuotationStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SQ_NOT_DRAFT);
        }
    }

    private boolean isLockedByPo(UUID supplierQuotationId) {
        return poLockChecker
                .map(checker -> checker.hasConfirmedOrLaterPo(supplierQuotationId))
                .orElse(false);
    }

    private boolean isExpired(SupplierQuotation sq) {
        if (sq.getValidUntil() == null) {
            return false;
        }
        return (sq.getStatus() == SupplierQuotationStatus.ACTIVE
                || sq.getStatus() == SupplierQuotationStatus.ACCEPTED)
                && sq.getValidUntil().isBefore(LocalDate.now(purchasingClock));
    }

    public static BigDecimal computeConvertedPreVatUnitCost(
            BigDecimal unitPrice,
            BigDecimal conversionFactor,
            boolean priceIncludesVat,
            BigDecimal vatRate) {
        return com.aquasuite.ims.service.purchasing.helper.PriceConversion.toBaseUnitCost(
                unitPrice, conversionFactor, priceIncludesVat, vatRate);
    }

    private SupplierQuotationResponse toDetailResponse(
            SupplierQuotation sq,
            Supplier supplier,
            QuotationRequest rfq) {
        Set<UUID> variantIds = sq.getItems().stream()
                .map(SupplierQuotationItem::getVariantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, CatalogSkuSummaryDto> skuMap = variantIds.isEmpty()
                ? Collections.emptyMap()
                : catalogApi.getSkuSummaries(variantIds);

        Map<UUID, String> userNames = new HashMap<>();
        List<SupplierQuotationResponse.SupplierQuotationItemResponse> itemResponses = sq.getItems().stream()
                .map(it -> {
                    CatalogSkuSummaryDto sku = it.getVariantId() != null ? skuMap.get(it.getVariantId()) : null;
                    return SupplierQuotationResponse.SupplierQuotationItemResponse.builder()
                            .supplierQuotationItemId(it.getSupplierQuotationItemId())
                            .rfqItemId(it.getRfqItemId())
                            .variantId(it.getVariantId())
                            .internalSku(sku != null ? sku.sku() : null)
                            .internalProductName(sku != null
                                    ? (sku.productName() != null ? sku.productName() : sku.variantName())
                                    : null)
                            .internalUnit(sku != null ? sku.unit() : null)
                            .supplierItemCode(it.getSupplierItemCode())
                            .supplierItemName(it.getSupplierItemName())
                            .uom(it.getUom())
                            .conversionFactor(it.getConversionFactor())
                            .minQty(it.getMinQty())
                            .unitPrice(it.getUnitPrice())
                            .convertedPreVatUnitCost(computeConvertedPreVatUnitCost(
                                    it.getUnitPrice(),
                                    it.getConversionFactor(),
                                    sq.isPriceIncludesVat(),
                                    sq.getVatRate()))
                            .leadTimeDays(it.getLeadTimeDays())
                            .note(it.getNote())
                            .sortOrder(it.getSortOrder())
                            .build();
                })
                .toList();

        List<SupplierQuotationResponse.SupplierQuotationAttachmentResponse> attachmentResponses =
                sq.getAttachments().stream()
                        .map(att -> SupplierQuotationResponse.SupplierQuotationAttachmentResponse.builder()
                                .attachmentId(att.getAttachmentId())
                                .fileName(att.getFileName())
                                .mimeType(att.getMimeType())
                                .fileSize(att.getFileSize())
                                .uploadedBy(att.getUploadedBy())
                                .uploadedByName(resolveUserName(att.getUploadedBy(), userNames))
                                .uploadedAt(att.getUploadedAt())
                                .build())
                        .toList();

        SupplierContract linkedContract = contractRepository != null
                ? contractRepository.findFirstBySourceQuotationIdAndStatusNotOrderByCreatedAtDesc(
                        sq.getSupplierQuotationId(), SupplierContractStatus.ARCHIVED).orElse(null)
                : null;

        return SupplierQuotationResponse.builder()
                .supplierQuotationId(sq.getSupplierQuotationId())
                .quotationCode(sq.getQuotationCode())
                .supplierId(sq.getSupplierId())
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .rfqId(sq.getRfqId())
                .rfqCode(rfq != null ? rfq.getRfqCode() : null)
                .supplierQuoteNo(sq.getSupplierQuoteNo())
                .status(sq.getStatus())
                .expired(isExpired(sq))
                .lockedByPo(isLockedByPo(sq.getSupplierQuotationId()))
                .quotationDate(sq.getQuotationDate())
                .validUntil(sq.getValidUntil())
                .currency(sq.getCurrency())
                .priceIncludesVat(sq.isPriceIncludesVat())
                .vatRate(sq.getVatRate())
                .paymentTerms(sq.getPaymentTerms())
                .leadTimeDays(sq.getLeadTimeDays())
                .deliveryTerms(sq.getDeliveryTerms())
                .note(sq.getNote())
                .createdBy(sq.getCreatedBy())
                .createdByName(resolveUserName(sq.getCreatedBy(), userNames))
                .verifiedBy(sq.getVerifiedBy())
                .verifiedByName(resolveUserName(sq.getVerifiedBy(), userNames))
                .verifiedAt(sq.getVerifiedAt())
                .acceptedBy(sq.getAcceptedBy())
                .acceptedByName(resolveUserName(sq.getAcceptedBy(), userNames))
                .acceptedAt(sq.getAcceptedAt())
                .archivedBy(sq.getArchivedBy())
                .archivedAt(sq.getArchivedAt())
                .archiveReason(sq.getArchiveReason())
                .clonedFromId(sq.getClonedFromId())
                .linkedContractId(linkedContract != null ? linkedContract.getSupplierContractId() : null)
                .linkedContractCode(linkedContract != null ? linkedContract.getContractCode() : null)
                .version(sq.getVersion())
                .createdAt(sq.getCreatedAt())
                .updatedAt(sq.getUpdatedAt())
                .items(itemResponses)
                .attachments(attachmentResponses)
                .build();
    }

    private String resolveUserName(UUID userId, Map<UUID, String> cache) {
        if (userId == null) return null;
        return cache.computeIfAbsent(userId, id -> {
            UserSummaryDto user = iamApi.getUserById(id);
            return user != null ? user.fullName() : null;
        });
    }

    private static String normalizeBlank(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static String normalizeCurrency(String currency) {
        return (currency == null || currency.isBlank()) ? "VND" : currency.trim().toUpperCase(Locale.ROOT);
    }
}
