package com.aquasuite.ims.service.purchasing.impl;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateContractAmendmentRequest;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierContractRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierContractActionRequest;
import com.aquasuite.ims.dto.purchasing.request.SupplierContractFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierContractRequest;
import com.aquasuite.ims.dto.purchasing.response.ApplicableContractResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractAlertResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractAmendmentResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierContractUsageResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierQuotationExcelPreviewResponse;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.entity.purchasing.SupplierContractAmendment;
import com.aquasuite.ims.entity.purchasing.SupplierContractAttachment;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.entity.purchasing.SupplierVariantMapping;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.ContractAlertType;
import com.aquasuite.ims.enums.purchasing.ContractAmendmentField;
import com.aquasuite.ims.enums.purchasing.ContractAttachmentKind;
import com.aquasuite.ims.enums.purchasing.ContractCommitmentType;
import com.aquasuite.ims.enums.purchasing.ContractPaymentType;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.integration.storage.ContentTypeMagicDetector;
import com.aquasuite.ims.integration.storage.PrivateObjectStorageService;
import com.aquasuite.ims.integration.storage.StorageException;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractAmendmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractAttachmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.repository.purchasing.SupplierVariantMappingRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.purchasing.SupplierContractService;
import com.aquasuite.ims.service.purchasing.helper.ExcelPreviewParser;
import com.aquasuite.ims.service.purchasing.helper.ContractCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.ContractEffectiveStatusResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractOverlapChecker;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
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
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
public class SupplierContractServiceImpl implements SupplierContractService {

    private static final long MAX_ATTACHMENT_SIZE = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_ATTACHMENT_MIMES = Set.of(
            ContentTypeMagicDetector.MIME_PNG,
            ContentTypeMagicDetector.MIME_JPEG,
            ContentTypeMagicDetector.MIME_WEBP,
            ContentTypeMagicDetector.MIME_PDF,
            ContentTypeMagicDetector.MIME_XLS,
            ContentTypeMagicDetector.MIME_XLSX
    );

    private final SupplierContractRepository contractRepository;
    private final SupplierContractAmendmentRepository amendmentRepository;
    private final SupplierContractAttachmentRepository attachmentRepository;
    private final SupplierVariantMappingRepository mappingRepository;
    private final SupplierQuotationRepository quotationRepository;
    private final SupplierRepository supplierRepository;
    private final CatalogLookupService catalogApi;
    private final IamQueryService iamApi;
    private final ContractCodeGenerator codeGenerator;
    private final ContractEffectiveStatusResolver effectiveStatusResolver;
    private final ContractOverlapChecker overlapChecker;
    private final PrivateObjectStorageService objectStorageService;

    private com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository purchaseOrderRepository;
    private com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery contractUsageQuery;
    private com.aquasuite.ims.service.purchasing.helper.ContractAlertEvaluator contractAlertEvaluator =
            new com.aquasuite.ims.service.purchasing.helper.ContractAlertEvaluator();
    private Clock purchasingClock = Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Autowired(required = false)
    public void setContractAlertEvaluator(
            com.aquasuite.ims.service.purchasing.helper.ContractAlertEvaluator contractAlertEvaluator) {
        if (contractAlertEvaluator != null) {
            this.contractAlertEvaluator = contractAlertEvaluator;
        }
    }

    @Autowired(required = false)
    public void setPurchaseOrderRepository(
            com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository purchaseOrderRepository) {
        this.purchaseOrderRepository = purchaseOrderRepository;
    }

    @Autowired(required = false)
    public void setContractUsageQuery(
            com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery contractUsageQuery) {
        this.contractUsageQuery = contractUsageQuery;
    }

    @Autowired(required = false)
    public void setPurchasingClock(@Qualifier("purchasingClock") Clock purchasingClock) {
        if (purchasingClock != null) {
            this.purchasingClock = purchasingClock;
        }
    }

    @Override
    @Transactional
    public SupplierContractResponse createDraft(CreateSupplierContractRequest request) {
        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, request.getSupplierId()));
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        validateHeaderRules(
                supplier.getSupplierId(),
                null,
                request.getContractNo(),
                request.getEffectiveFrom(),
                request.getEffectiveTo(),
                request.getCurrency(),
                request.isPriceIncludesVat(),
                request.getVatRate(),
                request.getPaymentType(),
                request.getPaymentDays(),
                request.getPaymentDueDate());

        Map<UUID, CatalogSkuSummaryDto> skuMap = validateItems(request.getItems());

        UUID actorId = resolveActorId();
        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(UUID.randomUUID())
                .contractCode(codeGenerator.generateContractCode())
                .contractNo(trimToNull(request.getContractNo()))
                .supplierId(supplier.getSupplierId())
                .status(SupplierContractStatus.DRAFT)
                .signedDate(request.getSignedDate())
                .effectiveFrom(request.getEffectiveFrom())
                .effectiveTo(request.getEffectiveTo())
                .commitmentType(request.getCommitmentType() != null
                        ? request.getCommitmentType() : ContractCommitmentType.NONE)
                .paymentType(request.getPaymentType() != null
                        ? request.getPaymentType() : ContractPaymentType.NET_DAYS)
                .paymentDays(request.getPaymentDays())
                .paymentDueDate(request.getPaymentDueDate())
                .paymentNote(trimToNull(request.getPaymentNote()))
                .currency(normalizeCurrency(request.getCurrency()))
                .priceIncludesVat(request.isPriceIncludesVat())
                .vatRate(request.isPriceIncludesVat() ? request.getVatRate() : null)
                .maxTotalAmount(request.getMaxTotalAmount())
                .deliveryTerms(trimToNull(request.getDeliveryTerms()))
                .note(trimToNull(request.getNote()))
                .createdBy(actorId)
                .build();

        applyItemsToContract(contract, request.getItems());
        SupplierContract saved = contractRepository.save(contract);
        return toDetailResponse(saved, supplier, Collections.emptyList(), Collections.emptyList(), skuMap);
    }

    @Override
    @Transactional
    public SupplierContractResponse updateDraft(UUID id, UpdateSupplierContractRequest request) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (contract.getStatus() != SupplierContractStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SC_NOT_DRAFT);
        }
        assertVersionMatches(contract, request.getVersion());

        Supplier supplier = supplierRepository.findById(contract.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, contract.getSupplierId()));

        validateHeaderRules(
                contract.getSupplierId(),
                contract.getSupplierContractId(),
                request.getContractNo(),
                request.getEffectiveFrom(),
                request.getEffectiveTo(),
                request.getCurrency(),
                request.isPriceIncludesVat(),
                request.getVatRate(),
                request.getPaymentType(),
                request.getPaymentDays(),
                request.getPaymentDueDate());

        Map<UUID, CatalogSkuSummaryDto> skuMap = validateItems(request.getItems());

        contract.setContractNo(trimToNull(request.getContractNo()));
        contract.setSignedDate(request.getSignedDate());
        contract.setEffectiveFrom(request.getEffectiveFrom());
        contract.setEffectiveTo(request.getEffectiveTo());
        contract.setCommitmentType(request.getCommitmentType());
        contract.setPaymentType(request.getPaymentType());
        contract.setPaymentDays(request.getPaymentDays());
        contract.setPaymentDueDate(request.getPaymentDueDate());
        contract.setPaymentNote(trimToNull(request.getPaymentNote()));
        contract.setCurrency(normalizeCurrency(request.getCurrency()));
        contract.setPriceIncludesVat(request.isPriceIncludesVat());
        contract.setVatRate(request.isPriceIncludesVat() ? request.getVatRate() : null);
        contract.setMaxTotalAmount(request.getMaxTotalAmount());
        contract.setDeliveryTerms(trimToNull(request.getDeliveryTerms()));
        contract.setNote(trimToNull(request.getNote()));

        contract.getItems().clear();
        applyItemsToContract(contract, request.getItems());

        SupplierContract saved = contractRepository.save(contract);
        return toDetailResponse(saved, supplier, Collections.emptyList(), Collections.emptyList(), skuMap);
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierContractResponse getDetail(UUID id) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        Supplier supplier = supplierRepository.findById(contract.getSupplierId()).orElse(null);
        return toDetailResponse(contract, supplier, Collections.emptyList(), Collections.emptyList(), null);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<SupplierContractListItemResponse> listContracts(SupplierContractFilterRequest filter) {
        int page = filter != null ? Math.max(0, filter.getPage()) : 0;
        int size = filter != null ? Math.min(100, Math.max(1, filter.getSize())) : 20;
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        LocalDate today = LocalDate.now(purchasingClock);
        Specification<SupplierContract> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null && filter.getSupplierId() != null) {
                predicates.add(cb.equal(root.get("supplierId"), filter.getSupplierId()));
            }
            if (filter != null && filter.getCommitmentType() != null) {
                predicates.add(cb.equal(root.get("commitmentType"), filter.getCommitmentType()));
            }
            if (filter != null && filter.getSearch() != null && !filter.getSearch().isBlank()) {
                String pattern = "%" + filter.getSearch().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("contractCode")), pattern),
                        cb.like(cb.lower(root.get("contractNo")), pattern)));
            }
            if (filter != null && filter.getEffectiveStatus() != null) {
                applyEffectiveStatusFilter(root, cb, predicates, filter.getEffectiveStatus(), today);
            }
            if (filter != null && filter.getExpiringWithinDays() != null && filter.getExpiringWithinDays() >= 0) {
                LocalDate horizon = today.plusDays(filter.getExpiringWithinDays());
                predicates.add(cb.equal(root.get("status"), SupplierContractStatus.ACTIVE));
                predicates.add(cb.greaterThanOrEqualTo(root.get("effectiveTo"), today));
                predicates.add(cb.lessThanOrEqualTo(root.get("effectiveTo"), horizon));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        if (filter != null && filter.getAlertType() != null) {
            List<SupplierContract> candidates = contractRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "createdAt"));
            Map<UUID, com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot> snapMap =
                    computeConsumptionBatchSafely(candidates);
            List<SupplierContract> matched = new ArrayList<>();
            Map<UUID, com.aquasuite.ims.service.purchasing.helper.ContractAlertEvaluator.AlertEvaluation> evalMap =
                    new HashMap<>();
            for (SupplierContract c : candidates) {
                var eval = contractAlertEvaluator.evaluate(c, snapMap.get(c.getSupplierContractId()), today);
                if (eval.alertTypes().contains(filter.getAlertType())) {
                    matched.add(c);
                    evalMap.put(c.getSupplierContractId(), eval);
                }
            }
            int fromIdx = Math.min(page * size, matched.size());
            int toIdx = Math.min(fromIdx + size, matched.size());
            List<SupplierContract> slice = matched.subList(fromIdx, toIdx);
            Map<UUID, Supplier> supplierMap = loadSupplierMap(slice);
            List<SupplierContractListItemResponse> items = slice.stream()
                    .map(c -> toListItemResponse(
                            c,
                            supplierMap.get(c.getSupplierId()),
                            today,
                            evalMap.get(c.getSupplierContractId())))
                    .toList();
            int totalPages = size == 0 ? 0 : (int) Math.ceil((double) matched.size() / size);
            return new PageResponse<>(items, page, size, matched.size(), totalPages);
        }

        Page<SupplierContract> pageData = contractRepository.findAll(spec, pageable);
        Map<UUID, Supplier> supplierMap = loadSupplierMap(pageData.getContent());
        Map<UUID, com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot> snapMap =
                computeConsumptionBatchSafely(pageData.getContent());

        return PageResponse.from(pageData, c -> {
            var snap = snapMap.get(c.getSupplierContractId());
            var eval = contractAlertEvaluator.evaluate(c, snap, today);
            return toListItemResponse(c, supplierMap.get(c.getSupplierId()), today, eval);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierContractAlertResponse> listAlerts() {
        LocalDate today = LocalDate.now(purchasingClock);
        List<SupplierContract> effective = contractRepository.findEffectiveContractsOnDate(null, today);
        if (effective.isEmpty()) {
            return Collections.emptyList();
        }
        Map<UUID, Supplier> supplierMap = loadSupplierMap(effective);
        Map<UUID, com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot> snapMap =
                computeConsumptionBatchSafely(effective);

        List<SupplierContractAlertResponse> alerts = new ArrayList<>();
        for (SupplierContract c : effective) {
            var eval = contractAlertEvaluator.evaluate(c, snapMap.get(c.getSupplierContractId()), today);
            if (!eval.hasAlerts()) {
                continue;
            }
            Supplier supp = supplierMap.get(c.getSupplierId());
            alerts.add(SupplierContractAlertResponse.builder()
                    .supplierContractId(c.getSupplierContractId())
                    .contractCode(c.getContractCode())
                    .contractNo(c.getContractNo())
                    .supplierId(c.getSupplierId())
                    .supplierName(supp != null ? supp.getSupplierName() : null)
                    .commitmentType(c.getCommitmentType())
                    .effectiveFrom(c.getEffectiveFrom())
                    .effectiveTo(c.getEffectiveTo())
                    .daysRemaining(eval.daysRemaining())
                    .valueProgressPercent(eval.valueProgressPercent())
                    .maxSkuProgressPercent(eval.maxSkuProgressPercent())
                    .alertTypes(eval.alertTypes())
                    .messages(eval.messages())
                    .build());
        }

        alerts.sort(Comparator
                .comparingLong(SupplierContractAlertResponse::daysRemaining)
                .thenComparing(a -> a.contractCode() != null ? a.contractCode() : ""));
        return alerts;
    }

    private Map<UUID, Supplier> loadSupplierMap(List<SupplierContract> contracts) {
        Set<UUID> supplierIds = contracts.stream()
                .map(SupplierContract::getSupplierId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return supplierIds.isEmpty()
                ? Collections.emptyMap()
                : supplierRepository.findAllById(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity(), (a, b) -> a));
    }

    private Map<UUID, com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot> computeConsumptionBatchSafely(
            List<SupplierContract> contracts) {
        if (contractUsageQuery == null || contracts == null || contracts.isEmpty()) {
            return Collections.emptyMap();
        }
        return contractUsageQuery.computeConsumptionBatch(contracts);
    }

    private SupplierContractListItemResponse toListItemResponse(
            SupplierContract c,
            Supplier supp,
            LocalDate today,
            com.aquasuite.ims.service.purchasing.helper.ContractAlertEvaluator.AlertEvaluation eval) {
        return SupplierContractListItemResponse.builder()
                .supplierContractId(c.getSupplierContractId())
                .contractCode(c.getContractCode())
                .contractNo(c.getContractNo())
                .supplierId(c.getSupplierId())
                .supplierCode(supp != null ? supp.getSupplierCode() : null)
                .supplierName(supp != null ? supp.getSupplierName() : null)
                .status(c.getStatus())
                .effectiveStatus(effectiveStatusResolver.resolve(c, today))
                .commitmentType(c.getCommitmentType())
                .paymentType(c.getPaymentType())
                .paymentDays(c.getPaymentDays())
                .paymentDueDate(c.getPaymentDueDate())
                .effectiveFrom(c.getEffectiveFrom())
                .effectiveTo(c.getEffectiveTo())
                .maxTotalAmount(c.getMaxTotalAmount())
                .itemCount(c.getItems() != null ? c.getItems().size() : 0)
                .attachmentCount(c.getAttachments() != null ? c.getAttachments().size() : 0)
                .valueProgressPercent(eval != null ? eval.valueProgressPercent() : null)
                .alertTypes(eval != null && !eval.alertTypes().isEmpty() ? eval.alertTypes() : null)
                .createdAt(c.getCreatedAt())
                .build();
    }

    @Override
    @Transactional
    public SupplierContractResponse createFromQuotation(UUID quotationId) {
        SupplierQuotation sq = quotationRepository.findById(quotationId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, quotationId));
        if (sq.getStatus() != SupplierQuotationStatus.ACCEPTED) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_NOT_ACCEPTED);
        }
        if (sq.getCurrency() != null && !"VND".equalsIgnoreCase(sq.getCurrency().trim())) {
            throw new AppException(PurchasingErrorCode.SC_CURRENCY_UNSUPPORTED);
        }
        contractRepository.findFirstBySourceQuotationIdAndStatusNotOrderByCreatedAtDesc(
                        sq.getSupplierQuotationId(), SupplierContractStatus.ARCHIVED)
                .ifPresent(existing -> {
                    throw new AppException(
                            PurchasingErrorCode.SC_QUOTATION_ALREADY_HAS_CONTRACT,
                            existing.getContractCode());
                });
        Supplier supplier = supplierRepository.findById(sq.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, sq.getSupplierId()));

        LocalDate today = LocalDate.now(purchasingClock);
        LocalDate effectiveTo = (sq.getValidUntil() != null && !sq.getValidUntil().isBefore(today))
                ? sq.getValidUntil()
                : today.plusMonths(12);

        List<String> skippedMessages = new ArrayList<>();
        Map<UUID, List<SupplierQuotationItem>> byVariant = new LinkedHashMap<>();
        for (SupplierQuotationItem sqItem : sq.getItems()) {
            if (sqItem.getVariantId() == null) {
                skippedMessages.add(String.format(
                        "Dòng '%s' chưa map SKU nội bộ nên được bỏ qua",
                        sqItem.getSupplierItemName()));
                continue;
            }
            byVariant.computeIfAbsent(sqItem.getVariantId(), k -> new ArrayList<>()).add(sqItem);
        }

        if (byVariant.isEmpty()) {
            throw new AppException(PurchasingErrorCode.SC_EMPTY_ITEMS);
        }

        SupplierContract contract = SupplierContract.builder()
                .supplierContractId(UUID.randomUUID())
                .contractCode(codeGenerator.generateContractCode())
                .supplierId(supplier.getSupplierId())
                .status(SupplierContractStatus.DRAFT)
                .effectiveFrom(today)
                .effectiveTo(effectiveTo)
                .commitmentType(ContractCommitmentType.NONE)
                .paymentType(ContractPaymentType.NET_DAYS)
                .paymentDays(30)
                .paymentNote(trimToNull(sq.getPaymentTerms()))
                .currency("VND")
                .priceIncludesVat(sq.isPriceIncludesVat())
                .vatRate(sq.isPriceIncludesVat() ? sq.getVatRate() : null)
                .deliveryTerms(trimToNull(sq.getDeliveryTerms()))
                .note(trimToNull(sq.getNote()))
                .sourceQuotationId(sq.getSupplierQuotationId())
                .createdBy(resolveActorId())
                .build();

        int sortOrder = 0;
        for (Map.Entry<UUID, List<SupplierQuotationItem>> entry : byVariant.entrySet()) {
            List<SupplierQuotationItem> tiers = entry.getValue();
            SupplierQuotationItem chosen = tiers.stream()
                    .min(Comparator.comparing(SupplierQuotationItem::getMinQty))
                    .orElse(tiers.get(0));
            if (tiers.size() > 1) {
                skippedMessages.add(String.format(
                        "SKU %s có %d bậc MOQ trong báo giá: hợp đồng lấy mức bậc MOQ thấp nhất (%s)",
                        chosen.getSupplierItemName(), tiers.size(), chosen.getMinQty()));
            }
            contract.addItem(SupplierContractItem.builder()
                    .supplierContractItemId(UUID.randomUUID())
                    .variantId(chosen.getVariantId())
                    .supplierItemCode(trimToNull(chosen.getSupplierItemCode()))
                    .supplierItemName(trimToNull(chosen.getSupplierItemName()))
                    .uom(chosen.getUom())
                    .conversionFactor(chosen.getConversionFactor())
                    .unitPrice(chosen.getUnitPrice())
                    .note(chosen.getNote())
                    .sortOrder(sortOrder++)
                    .build());
        }

        SupplierContract saved = contractRepository.save(contract);
        return toDetailResponse(saved, supplier, Collections.emptyList(), skippedMessages, null);
    }

    @Override
    @Transactional
    public SupplierContractResponse createNewVersion(UUID id) {
        SupplierContract source = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (source.getStatus() == SupplierContractStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SC_INVALID_STATUS_TRANSITION);
        }

        LocalDate today = LocalDate.now(purchasingClock);
        LocalDate effectiveTo = (source.getEffectiveTo() != null && !source.getEffectiveTo().isBefore(today))
                ? source.getEffectiveTo()
                : today.plusMonths(12);

        com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot consumedSnap =
                (source.getCommitmentType() == ContractCommitmentType.COMMITTED && contractUsageQuery != null)
                        ? contractUsageQuery.computeConsumption(source)
                        : null;

        BigDecimal nextMaxTotal = source.getMaxTotalAmount();
        if (consumedSnap != null && nextMaxTotal != null) {
            BigDecimal remCap = nextMaxTotal.subtract(consumedSnap.consumedAmount());
            nextMaxTotal = remCap.compareTo(BigDecimal.ZERO) > 0 ? remCap : null;
        }

        SupplierContract newDraft = SupplierContract.builder()
                .supplierContractId(UUID.randomUUID())
                .contractCode(codeGenerator.generateContractCode())
                .contractNo(null) // Luôn xóa số hợp đồng văn bản để tránh đụng uq_sc_supplier_contract_no
                .supplierId(source.getSupplierId())
                .status(SupplierContractStatus.DRAFT)
                .effectiveFrom(today)
                .effectiveTo(effectiveTo)
                .commitmentType(source.getCommitmentType())
                .paymentType(source.getPaymentType())
                .paymentDays(source.getPaymentDays())
                .paymentDueDate(source.getPaymentDueDate())
                .paymentNote(source.getPaymentNote())
                .currency(source.getCurrency())
                .priceIncludesVat(source.isPriceIncludesVat())
                .vatRate(source.getVatRate())
                .maxTotalAmount(nextMaxTotal)
                .deliveryTerms(source.getDeliveryTerms())
                .note(source.getNote())
                .sourceQuotationId(source.getSourceQuotationId())
                .previousContractId(source.getSupplierContractId())
                .createdBy(resolveActorId())
                .build();

        if (source.getItems() != null) {
            int sortOrder = 0;
            for (SupplierContractItem item : source.getItems()) {
                BigDecimal nextQty = item.getContractQty();
                if (consumedSnap != null && nextQty != null) {
                    BigDecimal used = consumedSnap.consumedQtyByVariant()
                            .getOrDefault(item.getVariantId(), BigDecimal.ZERO);
                    BigDecimal rem = nextQty.subtract(used);
                    nextQty = rem.compareTo(BigDecimal.ZERO) > 0 ? rem : null;
                }
                newDraft.addItem(SupplierContractItem.builder()
                        .supplierContractItemId(UUID.randomUUID())
                        .variantId(item.getVariantId())
                        .supplierItemCode(item.getSupplierItemCode())
                        .supplierItemName(item.getSupplierItemName())
                        .uom(item.getUom())
                        .conversionFactor(item.getConversionFactor())
                        .unitPrice(item.getUnitPrice())
                        .contractQty(nextQty)
                        .note(item.getNote())
                        .sortOrder(sortOrder++)
                        .build());
            }
        }

        SupplierContract saved = contractRepository.save(newDraft);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        return toDetailResponse(saved, supplier, Collections.emptyList(), Collections.emptyList(), null);
    }

    @Override
    @Transactional
    public SupplierContractResponse activate(UUID id, SupplierContractActionRequest request) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (request != null && request.getVersion() != null) {
            assertVersionMatches(contract, request.getVersion());
        }
        if (contract.getStatus() != SupplierContractStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SC_INVALID_STATUS_TRANSITION);
        }

        Supplier supplier = supplierRepository.findById(contract.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, contract.getSupplierId()));
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }
        if (!"VND".equalsIgnoreCase(normalizeCurrency(contract.getCurrency()))) {
            throw new AppException(PurchasingErrorCode.SC_CURRENCY_UNSUPPORTED);
        }

        LocalDate today = LocalDate.now(purchasingClock);
        if (contract.getEffectiveTo() != null && contract.getEffectiveTo().isBefore(today)) {
            throw new AppException(PurchasingErrorCode.SC_EXPIRED);
        }
        if (request != null && request.getContractNo() != null && !request.getContractNo().isBlank()) {
            String trimmedContractNo = request.getContractNo().trim();
            if (contractRepository.existsActiveContractNo(
                    contract.getSupplierId(), trimmedContractNo, contract.getSupplierContractId())) {
                throw new AppException(PurchasingErrorCode.SC_DUPLICATE_CONTRACT_NO, trimmedContractNo);
            }
            contract.setContractNo(trimmedContractNo);
        }
        if (request != null && request.getSignedDate() != null) {
            contract.setSignedDate(request.getSignedDate());
        }
        if (contract.getContractNo() == null || contract.getContractNo().isBlank() || contract.getSignedDate() == null) {
            throw new AppException(PurchasingErrorCode.SC_SIGNATURE_INFO_REQUIRED);
        }
        boolean hasSignedContractFile = contract.getAttachments() != null && contract.getAttachments().stream()
                .anyMatch(att -> att.getKind() == ContractAttachmentKind.CONTRACT);
        if (!hasSignedContractFile) {
            throw new AppException(PurchasingErrorCode.SC_ATTACHMENT_REQUIRED);
        }
        if (contract.getItems() == null || contract.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.SC_EMPTY_ITEMS);
        }
        if (contract.isPriceIncludesVat() && contract.getVatRate() == null) {
            throw new AppException(PurchasingErrorCode.SC_VAT_RATE_REQUIRED);
        }
        validatePaymentTerms(contract.getPaymentType(), contract.getPaymentDays(), contract.getPaymentDueDate());

        List<UUID> variantIds = contract.getItems().stream().map(SupplierContractItem::getVariantId).toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);
        for (SupplierContractItem item : contract.getItems()) {
            CatalogSkuSummaryDto sku = skuMap.get(item.getVariantId());
            if (sku == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, item.getVariantId());
            }
            if (!"ACTIVE".equalsIgnoreCase(sku.status())) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_ACTIVE, sku.sku());
            }
            if (contract.getCommitmentType() == ContractCommitmentType.COMMITTED
                    && (item.getContractQty() == null || item.getContractQty().compareTo(BigDecimal.ZERO) <= 0)) {
                throw new AppException(PurchasingErrorCode.SC_CONTRACT_QTY_REQUIRED);
            }
        }

        overlapChecker.assertNoOverlap(contract, contract.getEffectiveFrom(), contract.getEffectiveTo());

        UUID actorId = resolveActorId();
        List<String> affectedDraftPoCodes = new ArrayList<>();
        if (contract.getPreviousContractId() != null) {
            contractRepository.findById(contract.getPreviousContractId()).ifPresent(prev -> {
                if (prev.getStatus() == SupplierContractStatus.ACTIVE) {
                    prev.setStatus(SupplierContractStatus.ARCHIVED);
                    prev.setArchivedBy(actorId);
                    prev.setArchivedAt(OffsetDateTime.now());
                    prev.setArchiveReason("SUPERSEDED");
                    contractRepository.save(prev);
                    if (purchaseOrderRepository != null) {
                        purchaseOrderRepository
                                .findBySupplierContractIdAndStatus(prev.getSupplierContractId(), PurchaseOrderStatus.DRAFT)
                                .stream()
                                .map(PurchaseOrder::getPoCode)
                                .forEach(affectedDraftPoCodes::add);
                    }
                }
            });
        }

        contract.setStatus(SupplierContractStatus.ACTIVE);
        contract.setVerifiedBy(actorId);
        contract.setVerifiedAt(OffsetDateTime.now());

        upsertVariantMappings(contract);
        SupplierContract saved = contractRepository.save(contract);
        return toDetailResponse(saved, supplier, affectedDraftPoCodes, Collections.emptyList(), skuMap);
    }

    @Override
    @Transactional
    public SupplierContractResponse archiveDraft(UUID id, SupplierContractActionRequest request) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (request != null && request.getVersion() != null) {
            assertVersionMatches(contract, request.getVersion());
        }
        if (contract.getStatus() != SupplierContractStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SC_NOT_DRAFT);
        }

        contract.setStatus(SupplierContractStatus.ARCHIVED);
        contract.setArchivedBy(resolveActorId());
        contract.setArchivedAt(OffsetDateTime.now());
        contract.setArchiveReason(request != null && trimToNull(request.getReason()) != null
                ? request.getReason().trim()
                : "Bỏ dở bản nháp");

        SupplierContract saved = contractRepository.save(contract);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        return toDetailResponse(saved, supplier, Collections.emptyList(), Collections.emptyList(), null);
    }

    @Override
    @Transactional
    public void deleteDraft(UUID id) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (contract.getStatus() != SupplierContractStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SC_NOT_DRAFT);
        }
        boolean hasPo = purchaseOrderRepository != null && purchaseOrderRepository.existsBySupplierContractId(id);
        boolean hasAmendments = amendmentRepository.existsBySupplierContractId(id);
        boolean hasChildVersions = contractRepository.existsByPreviousContractId(id);
        if (hasPo || hasAmendments || hasChildVersions) {
            throw new AppException(PurchasingErrorCode.SC_CANNOT_DELETE_IN_USE);
        }

        List<String> objectKeys = contract.getAttachments() == null
                ? Collections.emptyList()
                : contract.getAttachments().stream()
                        .map(SupplierContractAttachment::getObjectKey)
                        .filter(Objects::nonNull)
                        .toList();

        contractRepository.delete(contract);
        if (!objectKeys.isEmpty()) {
            Runnable cleanup = () -> objectKeys.forEach(objectStorageService::delete);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        cleanup.run();
                    }
                });
            } else {
                cleanup.run();
            }
        }
    }

    @Override
    @Transactional
    public SupplierContractResponse terminate(UUID id, SupplierContractActionRequest request) {
        if (request == null || request.getReason() == null || request.getReason().isBlank()) {
            throw new AppException(PurchasingErrorCode.SC_TERMINATE_REASON_REQUIRED);
        }
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (request.getVersion() != null) {
            assertVersionMatches(contract, request.getVersion());
        }
        if (contract.getStatus() != SupplierContractStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SC_INVALID_STATUS_TRANSITION);
        }

        contract.setStatus(SupplierContractStatus.TERMINATED);
        contract.setTerminatedBy(resolveActorId());
        contract.setTerminatedAt(OffsetDateTime.now());
        contract.setTerminateReason(request.getReason().trim());

        List<String> affectedDraftPoCodes = purchaseOrderRepository != null
                ? purchaseOrderRepository.findBySupplierContractIdAndStatus(id, PurchaseOrderStatus.DRAFT)
                        .stream()
                        .map(PurchaseOrder::getPoCode)
                        .toList()
                : Collections.emptyList();

        SupplierContract saved = contractRepository.save(contract);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        return toDetailResponse(saved, supplier, affectedDraftPoCodes, Collections.emptyList(), null);
    }

    @Override
    @Transactional
    public SupplierContractResponse.ContractAttachmentResponse uploadAttachment(
            UUID id,
            ContractAttachmentKind kind,
            UUID amendmentId,
            MultipartFile file) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        ContractAttachmentKind targetKind = kind != null ? kind : ContractAttachmentKind.CONTRACT;
        if (targetKind == ContractAttachmentKind.CONTRACT && contract.getStatus() != SupplierContractStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SC_NOT_DRAFT);
        }
        if (targetKind == ContractAttachmentKind.AMENDMENT && contract.getStatus() != SupplierContractStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SC_INVALID_STATUS_TRANSITION);
        }
        if (amendmentId != null) {
            SupplierContractAmendment amd = amendmentRepository.findById(amendmentId)
                    .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                            "Không tìm thấy phụ lục đính kèm"));
            if (!Objects.equals(amd.getSupplierContractId(), contract.getSupplierContractId())) {
                throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                        "Phụ lục không thuộc hợp đồng này");
            }
        }

        StorageUploadPolicy policy = new StorageUploadPolicy(
                "supplier-contracts/" + id,
                MAX_ATTACHMENT_SIZE,
                ALLOWED_ATTACHMENT_MIMES,
                true);

        StorageUploadPolicy.UploadResult uploadResult;
        try {
            uploadResult = objectStorageService.upload(policy, file);
        } catch (StorageException ex) {
            if (ex.getReason() == StorageException.FailureReason.STORAGE_UNAVAILABLE) {
                throw new AppException(PurchasingErrorCode.SC_STORAGE_UNAVAILABLE);
            }
            throw new AppException(PurchasingErrorCode.SC_FILE_TYPE_NOT_ALLOWED);
        }

        UUID actorId = resolveActorId();
        SupplierContractAttachment attachment = SupplierContractAttachment.builder()
                .attachmentId(UUID.randomUUID())
                .supplierContract(contract)
                .amendmentId(amendmentId)
                .kind(targetKind)
                .objectKey(uploadResult.objectKey())
                .fileName(uploadResult.sanitizedFileName())
                .mimeType(uploadResult.mimeType())
                .fileSize(uploadResult.fileSize())
                .uploadedBy(actorId)
                .uploadedAt(OffsetDateTime.now())
                .build();
        SupplierContractAttachment savedAtt = attachmentRepository.save(attachment);
        contract.getAttachments().add(savedAtt);
        return toAttachmentResponse(savedAtt);
    }

    @Override
    @Transactional
    public void deleteAttachment(UUID id, UUID attachmentId) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (contract.getStatus() != SupplierContractStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.SC_NOT_DRAFT);
        }
        SupplierContractAttachment att = attachmentRepository
                .findByAttachmentIdAndSupplierContract_SupplierContractId(attachmentId, id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_ATTACHMENT_NOT_FOUND));
        if (att.getKind() != ContractAttachmentKind.CONTRACT) {
            throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED, "Không được xóa tệp của phụ lục");
        }

        String objectKey = att.getObjectKey();
        contract.getAttachments().removeIf(a -> Objects.equals(a.getAttachmentId(), attachmentId));
        attachmentRepository.delete(att);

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
        SupplierContractAttachment att = attachmentRepository
                .findByAttachmentIdAndSupplierContract_SupplierContractId(attachmentId, id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_ATTACHMENT_NOT_FOUND));
        try {
            StorageUploadPolicy.StoredObject obj = objectStorageService.read(att.getObjectKey());
            return new StorageUploadPolicy.StoredObject(obj.content(), att.getMimeType(), att.getFileName());
        } catch (StorageException ex) {
            if (ex.getReason() == StorageException.FailureReason.NOT_FOUND) {
                throw new AppException(PurchasingErrorCode.SC_ATTACHMENT_NOT_FOUND);
            }
            throw new AppException(PurchasingErrorCode.SC_STORAGE_UNAVAILABLE);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierQuotationExcelPreviewResponse previewExcelAttachment(UUID id, UUID attachmentId) {
        SupplierContractAttachment att = attachmentRepository
                .findByAttachmentIdAndSupplierContract_SupplierContractId(attachmentId, id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_ATTACHMENT_NOT_FOUND));

        if (!ExcelPreviewParser.isExcelAttachment(att.getMimeType(), att.getFileName())) {
            throw new AppException(PurchasingErrorCode.SC_FILE_TYPE_NOT_ALLOWED);
        }

        try {
            StorageUploadPolicy.StoredObject obj = objectStorageService.read(att.getObjectKey());
            return ExcelPreviewParser.parse(obj.content(), att.getAttachmentId(), att.getFileName());
        } catch (StorageException ex) {
            if (ex.getReason() == StorageException.FailureReason.NOT_FOUND) {
                throw new AppException(PurchasingErrorCode.SC_ATTACHMENT_NOT_FOUND);
            }
            throw new AppException(PurchasingErrorCode.SC_STORAGE_UNAVAILABLE);
        }
    }

    @Override
    @Transactional
    public SupplierContractAmendmentResponse createAmendment(UUID id, CreateContractAmendmentRequest request) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        if (contract.getStatus() != SupplierContractStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SC_INVALID_STATUS_TRANSITION);
        }
        assertVersionMatches(contract, request.getVersion());

        LocalDate today = LocalDate.now(purchasingClock);
        String oldValue;
        String newValue;
        UUID targetItemId = null;

        switch (request.getFieldName()) {
            case EFFECTIVE_TO -> {
                LocalDate newTo = request.getNewEffectiveTo();
                if (newTo == null || !newTo.isAfter(contract.getEffectiveTo()) || newTo.isBefore(today)) {
                    throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                            "Ngày hết hạn mới phải lớn hơn ngày hết hạn hiện tại và không ở quá khứ");
                }
                overlapChecker.assertNoOverlap(contract, contract.getEffectiveFrom(), newTo);
                oldValue = contract.getEffectiveTo().toString();
                newValue = newTo.toString();
                contract.setEffectiveTo(newTo);
            }
            case MAX_TOTAL_AMOUNT -> {
                BigDecimal newCap = request.getNewMaxTotalAmount();
                if (newCap == null || newCap.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                            "Hạn mức tiền mới phải lớn hơn 0");
                }
                if (contractUsageQuery != null) {
                    BigDecimal consumed = contractUsageQuery.computeConsumption(contract).consumedAmount();
                    if (newCap.compareTo(consumed) < 0) {
                        throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                                "Hạn mức tiền mới không được nhỏ hơn giá trị đã tiêu thụ (" + consumed + ")");
                    }
                }
                oldValue = contract.getMaxTotalAmount() != null ? contract.getMaxTotalAmount().toPlainString() : null;
                newValue = newCap.toPlainString();
                contract.setMaxTotalAmount(newCap);
            }
            case ITEM_CONTRACT_QTY -> {
                if (request.getSupplierContractItemId() == null || request.getNewContractQty() == null
                        || request.getNewContractQty().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                            "Phải chọn dòng SKU và số lượng cam kết mới > 0");
                }
                SupplierContractItem item = contract.getItems().stream()
                        .filter(it -> Objects.equals(it.getSupplierContractItemId(), request.getSupplierContractItemId()))
                        .findFirst()
                        .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                                "Không tìm thấy dòng hàng trong hợp đồng"));
                if (contractUsageQuery != null) {
                    BigDecimal consumedQty = contractUsageQuery.computeConsumption(contract)
                            .consumedQtyByVariant()
                            .getOrDefault(item.getVariantId(), BigDecimal.ZERO);
                    if (request.getNewContractQty().compareTo(consumedQty) < 0) {
                        throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED,
                                "Số lượng cam kết mới không được nhỏ hơn số lượng đã tiêu thụ (" + consumedQty + ")");
                    }
                }
                targetItemId = item.getSupplierContractItemId();
                oldValue = item.getContractQty() != null ? item.getContractQty().toPlainString() : null;
                newValue = request.getNewContractQty().toPlainString();
                item.setContractQty(request.getNewContractQty());
            }
            default -> throw new AppException(PurchasingErrorCode.SC_AMENDMENT_NOT_ALLOWED, "Trường phụ lục không hợp lệ");
        }

        UUID actorId = resolveActorId();
        SupplierContractAmendment amendment = SupplierContractAmendment.builder()
                .amendmentId(UUID.randomUUID())
                .supplierContractId(contract.getSupplierContractId())
                .supplierContractItemId(targetItemId)
                .fieldName(request.getFieldName())
                .oldValue(oldValue)
                .newValue(newValue)
                .reason(request.getReason().trim())
                .createdBy(actorId)
                .createdAt(OffsetDateTime.now())
                .build();

        contract.setUpdatedAt(OffsetDateTime.now());
        contractRepository.save(contract);
        SupplierContractAmendment savedAmd = amendmentRepository.save(amendment);
        return toAmendmentResponse(savedAmd);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierContractAmendmentResponse> listAmendments(UUID id) {
        if (!contractRepository.existsById(id)) {
            throw new AppException(PurchasingErrorCode.SC_NOT_FOUND, id);
        }
        return amendmentRepository.findBySupplierContractIdOrderByCreatedAtDesc(id).stream()
                .map(this::toAmendmentResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierContractUsageResponse getUsage(UUID id) {
        SupplierContract contract = contractRepository.findById(id)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, id));
        com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot snap =
                contractUsageQuery != null
                        ? contractUsageQuery.computeConsumption(contract)
                        : new com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot(
                                Collections.emptyMap(), BigDecimal.ZERO, BigDecimal.ZERO, null, Collections.emptyList());

        List<UUID> variantIds = contract.getItems() == null
                ? Collections.emptyList()
                : contract.getItems().stream().map(SupplierContractItem::getVariantId).distinct().toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = variantIds.isEmpty()
                ? Collections.emptyMap()
                : catalogApi.getSkuSummaries(variantIds);

        List<SupplierContractUsageResponse.SkuUsageRow> skuRows = contract.getItems() == null
                ? Collections.emptyList()
                : contract.getItems().stream()
                        .map(item -> {
                            CatalogSkuSummaryDto sku = skuMap.get(item.getVariantId());
                            BigDecimal consumed = snap.consumedQtyByVariant()
                                    .getOrDefault(item.getVariantId(), BigDecimal.ZERO);
                            BigDecimal contractQty = item.getContractQty();
                            BigDecimal remaining = contractQty != null
                                    ? contractQty.subtract(consumed).max(BigDecimal.ZERO)
                                    : null;
                            BigDecimal pct = (contractQty != null && contractQty.compareTo(BigDecimal.ZERO) > 0)
                                    ? consumed.multiply(BigDecimal.valueOf(100))
                                            .divide(contractQty, 2, java.math.RoundingMode.HALF_UP)
                                    : null;
                            BigDecimal baseCost = com.aquasuite.ims.service.purchasing.helper.PriceConversion
                                    .toBaseUnitCost(item.getUnitPrice(), item.getConversionFactor(),
                                            contract.isPriceIncludesVat(), contract.getVatRate());
                            return SupplierContractUsageResponse.SkuUsageRow.builder()
                                    .supplierContractItemId(item.getSupplierContractItemId())
                                    .variantId(item.getVariantId())
                                    .internalSku(sku != null ? sku.sku() : null)
                                    .internalProductName(sku != null
                                            ? (sku.productName() != null ? sku.productName() : sku.variantName())
                                            : null)
                                    .internalUnit(sku != null ? sku.unit() : null)
                                    .convertedPreVatUnitCost(baseCost)
                                    .contractQty(contractQty)
                                    .consumedQty(consumed)
                                    .remainingQty(remaining)
                                    .progressPercent(pct)
                                    .build();
                        })
                        .toList();

        List<SupplierContractUsageResponse.ContractPoRow> poRows = snap.purchaseOrders().stream()
                .map(po -> SupplierContractUsageResponse.ContractPoRow.builder()
                        .purchaseOrderId(po.purchaseOrderId())
                        .poCode(po.poCode())
                        .status(po.status())
                        .countedAmount(po.countedAmount())
                        .build())
                .toList();

        BigDecimal remainingAmount = contract.getMaxTotalAmount() != null
                ? contract.getMaxTotalAmount().subtract(snap.consumedAmount()).max(BigDecimal.ZERO)
                : null;

        LocalDate today = LocalDate.now(purchasingClock);
        return SupplierContractUsageResponse.builder()
                .supplierContractId(contract.getSupplierContractId())
                .contractCode(contract.getContractCode())
                .commitmentType(contract.getCommitmentType())
                .effectiveStatus(effectiveStatusResolver.resolve(contract, today))
                .maxTotalAmount(contract.getMaxTotalAmount())
                .contractValue(snap.contractValue())
                .consumedAmount(snap.consumedAmount())
                .remainingAmount(remainingAmount)
                .valueProgressPercent(snap.valueProgressPercent())
                .skuProgress(skuRows)
                .purchaseOrders(poRows)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApplicableContractResponse> listApplicableContracts(UUID supplierId, List<UUID> variantIds) {
        LocalDate today = LocalDate.now(purchasingClock);
        List<SupplierContract> effective = contractRepository.findEffectiveContractsOnDate(supplierId, today);
        if (effective.isEmpty()) {
            return Collections.emptyList();
        }
        Set<UUID> filterVariantSet = (variantIds == null || variantIds.isEmpty())
                ? null
                : new HashSet<>(variantIds);

        List<SupplierContract> matchedContracts = effective.stream()
                .filter(c -> filterVariantSet == null || (c.getItems() != null
                        && c.getItems().stream().anyMatch(it -> filterVariantSet.contains(it.getVariantId()))))
                .toList();
        if (matchedContracts.isEmpty()) {
            return Collections.emptyList();
        }

        Set<UUID> suppIds = matchedContracts.stream().map(SupplierContract::getSupplierId).collect(Collectors.toSet());
        Map<UUID, Supplier> suppMap = supplierRepository.findAllById(suppIds).stream()
                .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity(), (a, b) -> a));

        Set<UUID> allVarIds = matchedContracts.stream()
                .flatMap(c -> c.getItems().stream().map(SupplierContractItem::getVariantId))
                .collect(Collectors.toSet());
        Map<UUID, CatalogSkuSummaryDto> skuMap = allVarIds.isEmpty()
                ? Collections.emptyMap()
                : catalogApi.getSkuSummaries(allVarIds);

        List<ApplicableContractResponse> out = new ArrayList<>();
        for (SupplierContract c : matchedContracts) {
            com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot snap =
                    contractUsageQuery != null
                            ? contractUsageQuery.computeConsumption(c)
                            : new com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery.ContractConsumptionSnapshot(
                                    Collections.emptyMap(), BigDecimal.ZERO, BigDecimal.ZERO, null, Collections.emptyList());
            Supplier supp = suppMap.get(c.getSupplierId());
            BigDecimal remAmt = c.getMaxTotalAmount() != null
                    ? c.getMaxTotalAmount().subtract(snap.consumedAmount()).max(BigDecimal.ZERO)
                    : null;

            List<ApplicableContractResponse.ApplicableItemRow> itemRows = c.getItems().stream()
                    .filter(it -> filterVariantSet == null || filterVariantSet.contains(it.getVariantId()))
                    .map(it -> {
                        CatalogSkuSummaryDto sku = skuMap.get(it.getVariantId());
                        BigDecimal usedQty = snap.consumedQtyByVariant()
                                .getOrDefault(it.getVariantId(), BigDecimal.ZERO);
                        BigDecimal remQty = it.getContractQty() != null
                                ? it.getContractQty().subtract(usedQty).max(BigDecimal.ZERO)
                                : null;
                        BigDecimal baseCost = com.aquasuite.ims.service.purchasing.helper.PriceConversion
                                .toBaseUnitCost(it.getUnitPrice(), it.getConversionFactor(),
                                        c.isPriceIncludesVat(), c.getVatRate());
                        return ApplicableContractResponse.ApplicableItemRow.builder()
                                .supplierContractItemId(it.getSupplierContractItemId())
                                .variantId(it.getVariantId())
                                .internalSku(sku != null ? sku.sku() : null)
                                .internalProductName(sku != null
                                        ? (sku.productName() != null ? sku.productName() : sku.variantName())
                                        : null)
                                .internalUnit(sku != null ? sku.unit() : null)
                                .uom(it.getUom())
                                .conversionFactor(it.getConversionFactor())
                                .convertedPreVatUnitCost(baseCost)
                                .contractQty(it.getContractQty())
                                .remainingQty(remQty)
                                .build();
                    })
                    .toList();

            out.add(ApplicableContractResponse.builder()
                    .supplierContractId(c.getSupplierContractId())
                    .contractCode(c.getContractCode())
                    .contractNo(c.getContractNo())
                    .supplierId(c.getSupplierId())
                    .supplierName(supp != null ? supp.getSupplierName() : null)
                    .commitmentType(c.getCommitmentType())
                    .paymentType(c.getPaymentType())
                    .paymentDays(c.getPaymentDays())
                    .paymentDueDate(c.getPaymentDueDate())
                    .effectiveFrom(c.getEffectiveFrom())
                    .effectiveTo(c.getEffectiveTo())
                    .maxTotalAmount(c.getMaxTotalAmount())
                    .remainingAmount(remAmt)
                    .items(itemRows)
                    .build());
        }
        return out;
    }

    // ==================== Private helpers ====================

    private void validateHeaderRules(
            UUID supplierId,
            UUID excludeContractId,
            String contractNo,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            String currency,
            boolean priceIncludesVat,
            BigDecimal vatRate,
            ContractPaymentType paymentType,
            Integer paymentDays,
            LocalDate paymentDueDate) {
        if (effectiveFrom == null || effectiveTo == null || effectiveTo.isBefore(effectiveFrom)) {
            throw new AppException(PurchasingErrorCode.SC_INVALID_DATE_RANGE);
        }
        if (!"VND".equalsIgnoreCase(normalizeCurrency(currency))) {
            throw new AppException(PurchasingErrorCode.SC_CURRENCY_UNSUPPORTED);
        }
        if (priceIncludesVat && vatRate == null) {
            throw new AppException(PurchasingErrorCode.SC_VAT_RATE_REQUIRED);
        }
        validatePaymentTerms(paymentType, paymentDays, paymentDueDate);
        String trimmedNo = trimToNull(contractNo);
        if (trimmedNo != null && contractRepository.existsActiveContractNo(supplierId, trimmedNo, excludeContractId)) {
            throw new AppException(PurchasingErrorCode.SC_DUPLICATE_CONTRACT_NO, trimmedNo);
        }
    }

    private void validatePaymentTerms(
            ContractPaymentType paymentType,
            Integer paymentDays,
            LocalDate paymentDueDate) {
        ContractPaymentType type = paymentType != null ? paymentType : ContractPaymentType.NET_DAYS;
        if (type == ContractPaymentType.NET_DAYS && (paymentDays == null || paymentDays < 0)) {
            throw new AppException(PurchasingErrorCode.SC_PAYMENT_TERMS_INVALID, "NET_DAYS yêu cầu paymentDays >= 0");
        }
        if (type == ContractPaymentType.SETTLE_BY_DATE && paymentDueDate == null) {
            throw new AppException(PurchasingErrorCode.SC_PAYMENT_TERMS_INVALID, "SETTLE_BY_DATE yêu cầu paymentDueDate");
        }
    }

    private Map<UUID, CatalogSkuSummaryDto> validateItems(List<CreateSupplierContractRequest.ContractItemInput> items) {
        if (items == null || items.isEmpty()) {
            throw new AppException(PurchasingErrorCode.SC_EMPTY_ITEMS);
        }
        Set<UUID> seenVariants = new HashSet<>();
        List<UUID> variantIds = new ArrayList<>();
        for (CreateSupplierContractRequest.ContractItemInput item : items) {
            if (!seenVariants.add(item.getVariantId())) {
                throw new AppException(PurchasingErrorCode.SC_DUPLICATE_VARIANT_IN_ITEMS, item.getVariantId());
            }
            variantIds.add(item.getVariantId());
        }
        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);
        for (UUID vid : variantIds) {
            CatalogSkuSummaryDto dto = skuMap.get(vid);
            if (dto == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, vid);
            }
            if (!"ACTIVE".equalsIgnoreCase(dto.status())) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_ACTIVE, dto.sku());
            }
        }
        return skuMap;
    }

    private void applyItemsToContract(
            SupplierContract contract,
            List<CreateSupplierContractRequest.ContractItemInput> inputs) {
        int sortOrder = 0;
        for (CreateSupplierContractRequest.ContractItemInput in : inputs) {
            contract.addItem(SupplierContractItem.builder()
                    .supplierContractItemId(UUID.randomUUID())
                    .variantId(in.getVariantId())
                    .supplierItemCode(trimToNull(in.getSupplierItemCode()))
                    .supplierItemName(trimToNull(in.getSupplierItemName()))
                    .uom(in.getUom().trim())
                    .conversionFactor(in.getConversionFactor() != null ? in.getConversionFactor() : BigDecimal.ONE)
                    .unitPrice(in.getUnitPrice())
                    .contractQty(in.getContractQty())
                    .note(trimToNull(in.getNote()))
                    .sortOrder(sortOrder++)
                    .build());
        }
    }

    private void upsertVariantMappings(SupplierContract contract) {
        for (SupplierContractItem item : contract.getItems()) {
            String itemCode = trimToNull(item.getSupplierItemCode());
            if (itemCode == null) {
                continue;
            }
            Optional<SupplierVariantMapping> existing = mappingRepository.findBySupplierIdAndItemCodeNormalized(
                    contract.getSupplierId(), itemCode);
            if (existing.isPresent()) {
                SupplierVariantMapping mapping = existing.get();
                mapping.setVariantId(item.getVariantId());
                if (item.getSupplierItemName() != null) {
                    mapping.setSupplierItemName(item.getSupplierItemName());
                }
                mapping.setSupplierUom(item.getUom());
                mapping.setConversionFactor(item.getConversionFactor());
                mappingRepository.save(mapping);
            } else {
                mappingRepository.save(SupplierVariantMapping.builder()
                        .mappingId(UUID.randomUUID())
                        .supplierId(contract.getSupplierId())
                        .variantId(item.getVariantId())
                        .supplierItemCode(itemCode)
                        .supplierItemName(item.getSupplierItemName())
                        .supplierUom(item.getUom())
                        .conversionFactor(item.getConversionFactor())
                        .build());
            }
        }
    }

    private void applyEffectiveStatusFilter(
            jakarta.persistence.criteria.Root<SupplierContract> root,
            jakarta.persistence.criteria.CriteriaBuilder cb,
            List<Predicate> predicates,
            SupplierContractEffectiveStatus status,
            LocalDate today) {
        switch (status) {
            case DRAFT -> predicates.add(cb.equal(root.get("status"), SupplierContractStatus.DRAFT));
            case TERMINATED -> predicates.add(cb.equal(root.get("status"), SupplierContractStatus.TERMINATED));
            case ARCHIVED -> predicates.add(cb.equal(root.get("status"), SupplierContractStatus.ARCHIVED));
            case NOT_YET_EFFECTIVE -> {
                predicates.add(cb.equal(root.get("status"), SupplierContractStatus.ACTIVE));
                predicates.add(cb.greaterThan(root.get("effectiveFrom"), today));
            }
            case EFFECTIVE -> {
                predicates.add(cb.equal(root.get("status"), SupplierContractStatus.ACTIVE));
                predicates.add(cb.lessThanOrEqualTo(root.get("effectiveFrom"), today));
                predicates.add(cb.greaterThanOrEqualTo(root.get("effectiveTo"), today));
            }
            case EXPIRED -> {
                predicates.add(cb.equal(root.get("status"), SupplierContractStatus.ACTIVE));
                predicates.add(cb.lessThan(root.get("effectiveTo"), today));
            }
        }
    }

    private SupplierContractResponse toDetailResponse(
            SupplierContract contract,
            Supplier supplier,
            List<String> affectedDraftPoCodes,
            List<String> skippedMessages,
            Map<UUID, CatalogSkuSummaryDto> prefetchedSkuMap) {
        List<UUID> variantIds = contract.getItems() == null
                ? Collections.emptyList()
                : contract.getItems().stream().map(SupplierContractItem::getVariantId).distinct().toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = prefetchedSkuMap != null
                ? prefetchedSkuMap
                : (variantIds.isEmpty() ? Collections.emptyMap() : catalogApi.getSkuSummaries(variantIds));

        List<SupplierContractResponse.ContractItemResponse> itemResponses = contract.getItems() == null
                ? Collections.emptyList()
                : contract.getItems().stream()
                        .map(it -> {
                            CatalogSkuSummaryDto sku = skuMap.get(it.getVariantId());
                            return SupplierContractResponse.ContractItemResponse.builder()
                                    .supplierContractItemId(it.getSupplierContractItemId())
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
                                    .unitPrice(it.getUnitPrice())
                                    .convertedPreVatUnitCost(com.aquasuite.ims.service.purchasing.helper.PriceConversion
                                            .toBaseUnitCost(
                                                    it.getUnitPrice(),
                                                    it.getConversionFactor(),
                                                    contract.isPriceIncludesVat(),
                                                    contract.getVatRate()))
                                    .contractQty(it.getContractQty())
                                    .note(it.getNote())
                                    .sortOrder(it.getSortOrder())
                                    .build();
                        })
                        .toList();

        List<SupplierContractResponse.ContractAttachmentResponse> attachmentResponses = contract.getAttachments() == null
                ? Collections.emptyList()
                : contract.getAttachments().stream().map(this::toAttachmentResponse).toList();

        String sourceQuotationCode = contract.getSourceQuotationId() != null
                ? quotationRepository.findById(contract.getSourceQuotationId())
                        .map(SupplierQuotation::getQuotationCode)
                        .orElse(null)
                : null;

        LocalDate today = LocalDate.now(purchasingClock);
        return SupplierContractResponse.builder()
                .supplierContractId(contract.getSupplierContractId())
                .contractCode(contract.getContractCode())
                .contractNo(contract.getContractNo())
                .supplierId(contract.getSupplierId())
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .status(contract.getStatus())
                .effectiveStatus(effectiveStatusResolver.resolve(contract, today))
                .signedDate(contract.getSignedDate())
                .effectiveFrom(contract.getEffectiveFrom())
                .effectiveTo(contract.getEffectiveTo())
                .commitmentType(contract.getCommitmentType())
                .paymentType(contract.getPaymentType())
                .paymentDays(contract.getPaymentDays())
                .paymentDueDate(contract.getPaymentDueDate())
                .paymentNote(contract.getPaymentNote())
                .currency(contract.getCurrency())
                .priceIncludesVat(contract.isPriceIncludesVat())
                .vatRate(contract.getVatRate())
                .maxTotalAmount(contract.getMaxTotalAmount())
                .deliveryTerms(contract.getDeliveryTerms())
                .note(contract.getNote())
                .sourceQuotationId(contract.getSourceQuotationId())
                .sourceQuotationCode(sourceQuotationCode)
                .previousContractId(contract.getPreviousContractId())
                .createdBy(contract.getCreatedBy())
                .createdByName(resolveUserName(contract.getCreatedBy()))
                .verifiedBy(contract.getVerifiedBy())
                .verifiedByName(resolveUserName(contract.getVerifiedBy()))
                .verifiedAt(contract.getVerifiedAt())
                .terminatedBy(contract.getTerminatedBy())
                .terminatedByName(resolveUserName(contract.getTerminatedBy()))
                .terminatedAt(contract.getTerminatedAt())
                .terminateReason(contract.getTerminateReason())
                .archivedBy(contract.getArchivedBy())
                .archivedAt(contract.getArchivedAt())
                .archiveReason(contract.getArchiveReason())
                .version(contract.getVersion())
                .createdAt(contract.getCreatedAt())
                .updatedAt(contract.getUpdatedAt())
                .items(itemResponses)
                .attachments(attachmentResponses)
                .affectedDraftPoCodes(affectedDraftPoCodes != null ? affectedDraftPoCodes : Collections.emptyList())
                .skippedMessages(skippedMessages != null ? skippedMessages : Collections.emptyList())
                .build();
    }

    private SupplierContractResponse.ContractAttachmentResponse toAttachmentResponse(SupplierContractAttachment att) {
        return SupplierContractResponse.ContractAttachmentResponse.builder()
                .attachmentId(att.getAttachmentId())
                .amendmentId(att.getAmendmentId())
                .kind(att.getKind() != null ? att.getKind().name() : ContractAttachmentKind.CONTRACT.name())
                .fileName(att.getFileName())
                .mimeType(att.getMimeType())
                .fileSize(att.getFileSize())
                .uploadedBy(att.getUploadedBy())
                .uploadedByName(resolveUserName(att.getUploadedBy()))
                .uploadedAt(att.getUploadedAt())
                .build();
    }

    private SupplierContractAmendmentResponse toAmendmentResponse(SupplierContractAmendment amd) {
        return SupplierContractAmendmentResponse.builder()
                .amendmentId(amd.getAmendmentId())
                .supplierContractId(amd.getSupplierContractId())
                .supplierContractItemId(amd.getSupplierContractItemId())
                .fieldName(amd.getFieldName())
                .oldValue(amd.getOldValue())
                .newValue(amd.getNewValue())
                .reason(amd.getReason())
                .createdBy(amd.getCreatedBy())
                .createdByName(resolveUserName(amd.getCreatedBy()))
                .createdAt(amd.getCreatedAt())
                .build();
    }

    private void assertVersionMatches(SupplierContract contract, Integer expectedVersion) {
        if (!Objects.equals(contract.getVersion(), expectedVersion)) {
            throw new AppException(PurchasingErrorCode.SC_VERSION_CONFLICT);
        }
    }

    private UUID resolveActorId() {
        UUID current = iamApi.getCurrentUserId();
        return current != null ? current : UUID.randomUUID();
    }

    private String resolveUserName(UUID userId) {
        if (userId == null) {
            return null;
        }
        try {
            UserSummaryDto user = iamApi.getUserById(userId);
            return user != null ? user.fullName() : null;
        } catch (AppException ex) {
            return null;
        }
    }

    private static String normalizeCurrency(String currency) {
        return (currency == null || currency.isBlank()) ? "VND" : currency.trim().toUpperCase(Locale.ROOT);
    }

    private static String trimToNull(String val) {
        if (val == null || val.isBlank()) {
            return null;
        }
        return val.trim();
    }
}
