package com.aquasuite.ims.service.purchasing.impl;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CloseOrCancelRfqRequest;
import com.aquasuite.ims.dto.purchasing.request.CreateRfqRequest;
import com.aquasuite.ims.dto.purchasing.request.MarkRfqSentRequest;
import com.aquasuite.ims.dto.purchasing.request.ReplenishmentCandidateFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.RfqFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateRfqRequest;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.dto.purchasing.response.RfqListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.RfqResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse;
import com.aquasuite.ims.dto.purchasing.response.VariantPurchaseOrderLineView;
import com.aquasuite.ims.dto.purchasing.response.VariantRfqSummaryView;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.inventory.SupplierProduct;
import com.aquasuite.ims.entity.purchasing.QuotationRequest;
import com.aquasuite.ims.entity.purchasing.QuotationRequestItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.RfqStatus;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.service.purchasing.PurchaseOrderTrackingQueryService;
import com.aquasuite.ims.service.purchasing.QuotationRequestService;
import com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.RfqCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.RfqZaloMessageBuilder;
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
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class QuotationRequestServiceImpl implements QuotationRequestService {

    private final QuotationRequestRepository rfqRepository;
    private final SupplierRepository supplierRepository;
    private final SupplierProductRepository supplierProductRepository;
    private final CatalogLookupService catalogApi;
    private final InventoryService inventoryApi;
    private final PurchaseOrderTrackingQueryService trackingQueryService;
    private final IamQueryService iamApi;
    private final RfqCodeGenerator rfqCodeGenerator;
    private final PurchaseOrderCalculator calculator;

    private SupplierContractRepository supplierContractRepository;
    private ContractUsageQuery contractUsageQuery;
    private Clock purchasingClock = Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Autowired(required = false)
    public void setSupplierContractRepository(SupplierContractRepository supplierContractRepository) {
        this.supplierContractRepository = supplierContractRepository;
    }

    @Autowired(required = false)
    public void setContractUsageQuery(ContractUsageQuery contractUsageQuery) {
        this.contractUsageQuery = contractUsageQuery;
    }

    @Autowired(required = false)
    public void setPurchasingClock(@Qualifier("purchasingClock") Clock purchasingClock) {
        if (purchasingClock != null) {
            this.purchasingClock = purchasingClock;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierOptionResponse> getActiveSuppliers() {
        return supplierRepository.findAll().stream()
                .filter(s -> s.getStatus() == SupplierStatus.ACTIVE)
                .sorted(Comparator.comparing(Supplier::getSupplierName, String.CASE_INSENSITIVE_ORDER))
                .map(s -> SupplierOptionResponse.builder()
                        .supplierId(s.getSupplierId())
                        .supplierCode(s.getSupplierCode())
                        .supplierName(s.getSupplierName())
                        .contactName(s.getContactName())
                        .phone(s.getPhone())
                        .email(s.getEmail())
                        .address(s.getAddress())
                        .build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogCategorySummaryDto> getActiveCategories() {
        return catalogApi.getActiveCategories();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ReplenishmentCandidateResponse> getReplenishmentCandidates(
            ReplenishmentCandidateFilterRequest filter) {
        List<ReplenishmentCandidateResponse> filtered = buildFilteredCandidates(filter);
        int page = Math.max(0, filter != null ? filter.getPage() : 0);
        int size = filter != null && filter.getSize() > 0 ? Math.min(filter.getSize(), 200) : 25;
        int from = Math.min(page * size, filtered.size());
        int to = Math.min(from + size, filtered.size());
        int totalPages = filtered.isEmpty() ? 0 : (int) Math.ceil((double) filtered.size() / size);
        return PageResponse.of(filtered.subList(from, to), page, size, filtered.size(), totalPages);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> getReplenishmentCandidateIds(ReplenishmentCandidateFilterRequest filter) {
        return buildFilteredCandidates(filter).stream()
                .map(ReplenishmentCandidateResponse::variantId)
                .toList();
    }

    private List<ReplenishmentCandidateResponse> buildFilteredCandidates(ReplenishmentCandidateFilterRequest filter) {
        UUID supplierId = filter != null ? filter.getSupplierId() : null;
        UUID categoryId = filter != null ? filter.getCategoryId() : null;
        StockConditionFilter condition = filter != null && filter.getStockCondition() != null
                ? filter.getStockCondition()
                : StockConditionFilter.ALL;
        BigDecimal thresholdQty = filter != null ? filter.getThresholdQty() : null;
        String keyword = (filter != null && filter.getKeyword() != null && !filter.getKeyword().isBlank())
                ? filter.getKeyword().trim().toLowerCase(Locale.ROOT)
                : null;
        boolean includeUnlinked = filter != null && filter.isIncludeUnlinkedSkus();

        Set<UUID> supplierProductIds = supplierId == null
                ? Collections.emptySet()
                : supplierProductRepository.findByIdSupplierId(supplierId).stream()
                        .map(sp -> sp.getId().getProductId())
                        .collect(Collectors.toSet());

        List<CatalogSkuSummaryDto> allSkus = catalogApi.getAllActiveSkus();
        if (allSkus.isEmpty()) {
            return Collections.emptyList();
        }

        // Lọc sơ bộ theo NCC và keyword trước khi truy vấn hàng loạt Catalog category / Inventory / RFQ
        List<CatalogSkuSummaryDto> preFiltered = allSkus.stream()
                .filter(sku -> supplierId == null || includeUnlinked
                        || (sku.productId() != null && supplierProductIds.contains(sku.productId())))
                .filter(sku -> matchesKeyword(sku, keyword))
                .toList();
        if (preFiltered.isEmpty()) {
            return Collections.emptyList();
        }

        Set<UUID> productIds = preFiltered.stream()
                .map(CatalogSkuSummaryDto::productId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, UUID> productCategoryMap = catalogApi.getProductCategoryIds(productIds);

        List<CatalogSkuSummaryDto> categoryFiltered = preFiltered.stream()
                .filter(sku -> categoryId == null
                        || (sku.productId() != null && categoryId.equals(productCategoryMap.get(sku.productId()))))
                .toList();
        if (categoryFiltered.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, String> categoryNameMap = catalogApi.getActiveCategories().stream()
                .collect(Collectors.toMap(
                        CatalogCategorySummaryDto::categoryId,
                        CatalogCategorySummaryDto::categoryName,
                        (a, b) -> a));

        List<UUID> variantIds = categoryFiltered.stream().map(CatalogSkuSummaryDto::variantId).toList();
        Map<UUID, StockSummaryDto> stockMap = inventoryApi.getStockSummaries(variantIds);
        Map<UUID, BigDecimal> incomingMap = trackingQueryService.findLinesByVariantIds(variantIds, false).stream()
                .collect(Collectors.toMap(
                        VariantPurchaseOrderLineView::variantId,
                        VariantPurchaseOrderLineView::remainingQty,
                        BigDecimal::add));
        Map<UUID, VariantRfqSummaryView> rfqMap = trackingQueryService.findOpenRfqSummariesByVariantIds(variantIds);

        ContractVariantOverlay contractOverlay = buildContractVariantOverlay(supplierId, variantIds);
        boolean canViewCost = canViewPurchaseCosts();

        List<ReplenishmentCandidateResponse> result = new ArrayList<>();
        for (CatalogSkuSummaryDto sku : categoryFiltered) {
            StockSummaryDto stock = stockMap.get(sku.variantId());
            BigDecimal onHand = stock != null && stock.onHandQty() != null ? stock.onHandQty() : BigDecimal.ZERO;
            BigDecimal reserved = stock != null && stock.reservedQty() != null ? stock.reservedQty() : BigDecimal.ZERO;
            BigDecimal available = stock != null && stock.availableQty() != null
                    ? stock.availableQty()
                    : onHand.subtract(reserved);
            BigDecimal minimum = stock != null && stock.minimumQty() != null ? stock.minimumQty() : BigDecimal.ZERO;
            BigDecimal maximum = stock != null ? stock.maximumQty() : null;

            if (!matchesStockCondition(condition, available, minimum, thresholdQty)) {
                continue;
            }

            BigDecimal incoming = incomingMap.getOrDefault(sku.variantId(), BigDecimal.ZERO);
            VariantRfqSummaryView rfqSummary = rfqMap.get(sku.variantId());
            int openRfqCount = rfqSummary != null ? rfqSummary.openRfqCount() : 0;
            BigDecimal pendingRfqQty = rfqSummary != null ? rfqSummary.pendingRfqQty() : BigDecimal.ZERO;
            String rfqState = rfqSummary != null ? rfqSummary.rfqState() : "NONE";

            UUID resolvedCategoryId = sku.productId() != null ? productCategoryMap.get(sku.productId()) : null;
            String resolvedCategoryName = resolvedCategoryId != null ? categoryNameMap.get(resolvedCategoryId) : null;
            boolean hasContract = contractOverlay.contractedVariants().contains(sku.variantId());
            BigDecimal contractRemainingQty = (hasContract && canViewCost)
                    ? contractOverlay.remainingByVariant().get(sku.variantId())
                    : null;

            result.add(ReplenishmentCandidateResponse.builder()
                    .variantId(sku.variantId())
                    .productId(sku.productId())
                    .sku(sku.sku())
                    .variantName(sku.variantName())
                    .productName(sku.productName() != null ? sku.productName() : sku.variantName())
                    .categoryId(resolvedCategoryId)
                    .categoryName(resolvedCategoryName)
                    .unit(sku.unit() != null ? sku.unit() : "cái")
                    .onHandQty(onHand)
                    .reservedQty(reserved)
                    .availableQty(available)
                    .minimumQty(minimum)
                    .maximumQty(maximum)
                    .incomingQty(incoming)
                    .openRfqCount(openRfqCount)
                    .pendingRfqQty(pendingRfqQty)
                    .rfqState(rfqState)
                    .suggestedQty(computeSuggestedRfqQty(available, minimum, maximum, incoming))
                    .linkedToSupplier(supplierId != null && sku.productId() != null
                            && supplierProductIds.contains(sku.productId()))
                    .hasContract(hasContract)
                    .contractRemainingQty(contractRemainingQty)
                    .build());
        }

        result.sort(Comparator
                .comparing((ReplenishmentCandidateResponse c) -> c.availableQty().compareTo(BigDecimal.ZERO) <= 0 ? 0 : 1)
                .thenComparing(ReplenishmentCandidateResponse::availableQty)
                .thenComparing(ReplenishmentCandidateResponse::sku));

        return result;
    }

    private boolean matchesKeyword(CatalogSkuSummaryDto sku, String keyword) {
        if (keyword == null) return true;
        return (sku.sku() != null && sku.sku().toLowerCase(Locale.ROOT).contains(keyword))
                || (sku.variantName() != null && sku.variantName().toLowerCase(Locale.ROOT).contains(keyword))
                || (sku.productName() != null && sku.productName().toLowerCase(Locale.ROOT).contains(keyword));
    }

    private boolean matchesStockCondition(
            StockConditionFilter condition,
            BigDecimal available,
            BigDecimal minimum,
            BigDecimal thresholdQty) {
        return switch (condition) {
            case ALL -> true;
            case OUT_OF_STOCK -> available.compareTo(BigDecimal.ZERO) <= 0;
            case LOW_STOCK -> available.compareTo(BigDecimal.ZERO) <= 0
                    || (minimum.compareTo(BigDecimal.ZERO) > 0 && available.compareTo(minimum) <= 0);
            case BELOW_QTY -> thresholdQty == null || available.compareTo(thresholdQty) < 0;
            case ABOVE_QTY -> thresholdQty == null || available.compareTo(thresholdQty) > 0;
        };
    }

    private BigDecimal computeSuggestedRfqQty(
            BigDecimal available,
            BigDecimal minimum,
            BigDecimal maximum,
            BigDecimal incoming) {
        if (maximum != null && maximum.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal deficit = maximum.subtract(available).subtract(incoming);
            return deficit.compareTo(BigDecimal.ONE) >= 0 ? deficit : BigDecimal.ONE;
        }
        BigDecimal projected = available.add(incoming);
        if (projected.compareTo(minimum) <= 0) {
            BigDecimal deficit = minimum.subtract(projected).add(BigDecimal.ONE);
            return deficit.compareTo(BigDecimal.ONE) >= 0 ? deficit : BigDecimal.ONE;
        }
        return BigDecimal.ONE;
    }

    @Override
    @Transactional
    public RfqResponse createRfq(CreateRfqRequest request) {
        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, request.getSupplierId()));
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.RFQ_EMPTY_ITEMS);
        }

        UUID actorId = iamApi.getCurrentUserId();
        String rfqCode = rfqCodeGenerator.generateRfqCode();

        QuotationRequest rfq = QuotationRequest.builder()
                .rfqId(UUID.randomUUID())
                .rfqCode(rfqCode)
                .supplierId(supplier.getSupplierId())
                .status(request.isMarkSent() ? RfqStatus.SENT : RfqStatus.DRAFT)
                .sentAt(request.isMarkSent() ? OffsetDateTime.now() : null)
                .note(request.getNote() != null ? request.getNote().trim() : null)
                .createdBy(actorId != null ? actorId : UUID.randomUUID())
                .messageText("")
                .build();

        List<RfqZaloMessageBuilder.RfqMessageLine> messageLines = populateItems(rfq, request.getItems());
        String finalMessage = (request.getMessageText() != null && !request.getMessageText().isBlank())
                ? request.getMessageText().trim()
                : RfqZaloMessageBuilder.buildMessage(rfqCode, messageLines);
        rfq.setMessageText(finalMessage);

        QuotationRequest saved = rfqRepository.save(rfq);
        return toRfqResponse(saved, supplier);
    }

    @Override
    @Transactional
    public RfqResponse updateRfq(UUID rfqId, UpdateRfqRequest request) {
        QuotationRequest rfq = rfqRepository.findById(rfqId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.RFQ_NOT_FOUND, rfqId));
        if (!Objects.equals(rfq.getVersion(), request.getVersion())) {
            throw new AppException(PurchasingErrorCode.RFQ_OPTIMISTIC_LOCK);
        }
        if (rfq.getStatus() != RfqStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.RFQ_NOT_DRAFT);
        }
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.RFQ_EMPTY_ITEMS);
        }

        Supplier supplier = supplierRepository.findById(rfq.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, rfq.getSupplierId()));

        rfq.clearItems();
        rfqRepository.flush();

        List<RfqZaloMessageBuilder.RfqMessageLine> messageLines = populateItems(rfq, request.getItems());
        rfq.setNote(request.getNote() != null ? request.getNote().trim() : null);
        String finalMessage = (request.getMessageText() != null && !request.getMessageText().isBlank())
                ? request.getMessageText().trim()
                : RfqZaloMessageBuilder.buildMessage(rfq.getRfqCode(), messageLines);
        rfq.setMessageText(finalMessage);

        QuotationRequest saved = rfqRepository.save(rfq);
        return toRfqResponse(saved, supplier);
    }

    private List<RfqZaloMessageBuilder.RfqMessageLine> populateItems(
            QuotationRequest rfq,
            List<CreateRfqRequest.RfqItemInput> inputs) {
        Set<UUID> seenVariants = new HashSet<>();
        List<UUID> variantIds = new ArrayList<>();
        for (CreateRfqRequest.RfqItemInput input : inputs) {
            if (!seenVariants.add(input.getVariantId())) {
                throw new AppException(PurchasingErrorCode.RFQ_DUPLICATE_SKU, input.getVariantId());
            }
            variantIds.add(input.getVariantId());
        }

        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);
        List<RfqZaloMessageBuilder.RfqMessageLine> messageLines = new ArrayList<>();

        int sortOrder = 0;
        for (CreateRfqRequest.RfqItemInput input : inputs) {
            CatalogSkuSummaryDto sku = skuMap.get(input.getVariantId());
            if (sku == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, input.getVariantId());
            }
            String unit = (sku.unit() != null && !sku.unit().isBlank()) ? sku.unit() : "cái";
            if (!calculator.isValidQuantity(input.getQuantity(), unit)) {
                throw new AppException(PurchasingErrorCode.RFQ_INVALID_QUANTITY, sku.sku());
            }
            String productName = (sku.productName() != null && !sku.productName().isBlank())
                    ? sku.productName()
                    : sku.variantName();

            QuotationRequestItem entityItem = QuotationRequestItem.builder()
                    .rfqItemId(UUID.randomUUID())
                    .variantId(sku.variantId())
                    .sku(sku.sku())
                    .productName(productName)
                    .unit(unit)
                    .quantity(input.getQuantity())
                    .note(input.getNote() != null ? input.getNote().trim() : null)
                    .sortOrder(sortOrder++)
                    .build();
            rfq.addItem(entityItem);
            messageLines.add(new RfqZaloMessageBuilder.RfqMessageLine(
                    productName, sku.sku(), input.getQuantity(), unit));
        }
        return messageLines;
    }

    @Override
    @Transactional(readOnly = true)
    public RfqResponse getRfqDetail(UUID rfqId) {
        QuotationRequest rfq = rfqRepository.findById(rfqId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.RFQ_NOT_FOUND, rfqId));
        Supplier supplier = supplierRepository.findById(rfq.getSupplierId()).orElse(null);
        return toRfqResponse(rfq, supplier);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RfqListItemResponse> listRfqs(RfqFilterRequest filter) {
        int page = filter != null ? Math.max(0, filter.getPage()) : 0;
        int size = (filter != null && filter.getSize() > 0) ? Math.min(filter.getSize(), 100) : 20;
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        Specification<QuotationRequest> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null && filter.getSupplierId() != null) {
                predicates.add(cb.equal(root.get("supplierId"), filter.getSupplierId()));
            }
            if (filter != null && filter.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), filter.getStatus()));
            }
            if (filter != null && filter.getSearch() != null && !filter.getSearch().isBlank()) {
                String pattern = "%" + filter.getSearch().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("rfqCode")), pattern));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<QuotationRequest> pageData = rfqRepository.findAll(spec, pageable);
        Set<UUID> supplierIds = pageData.getContent().stream().map(QuotationRequest::getSupplierId).collect(Collectors.toSet());
        Map<UUID, Supplier> supplierMap = supplierIds.isEmpty()
                ? Collections.emptyMap()
                : supplierRepository.findAllById(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity()));

        Map<UUID, String> userNames = new HashMap<>();
        return PageResponse.from(pageData, rfq -> {
            Supplier sup = supplierMap.get(rfq.getSupplierId());
            String creatorName = resolveUserName(rfq.getCreatedBy(), userNames);
            BigDecimal totalQty = rfq.getItems().stream()
                    .map(QuotationRequestItem::getQuantity)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return RfqListItemResponse.builder()
                    .rfqId(rfq.getRfqId())
                    .rfqCode(rfq.getRfqCode())
                    .supplierId(rfq.getSupplierId())
                    .supplierCode(sup != null ? sup.getSupplierCode() : null)
                    .supplierName(sup != null ? sup.getSupplierName() : null)
                    .status(rfq.getStatus())
                    .itemCount(rfq.getItems().size())
                    .totalQuantity(totalQty)
                    .sentAt(rfq.getSentAt())
                    .createdBy(rfq.getCreatedBy())
                    .createdByName(creatorName)
                    .createdAt(rfq.getCreatedAt())
                    .updatedAt(rfq.getUpdatedAt())
                    .build();
        });
    }

    @Override
    @Transactional
    public RfqResponse markSent(UUID rfqId, MarkRfqSentRequest request) {
        QuotationRequest rfq = rfqRepository.findById(rfqId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.RFQ_NOT_FOUND, rfqId));
        if (request != null && request.getVersion() != null && !Objects.equals(rfq.getVersion(), request.getVersion())) {
            throw new AppException(PurchasingErrorCode.RFQ_OPTIMISTIC_LOCK);
        }
        if (rfq.getStatus() != RfqStatus.DRAFT && rfq.getStatus() != RfqStatus.SENT) {
            throw new AppException(PurchasingErrorCode.RFQ_INVALID_STATUS_TRANSITION);
        }
        if (request != null && request.getMessageText() != null && !request.getMessageText().isBlank()) {
            rfq.setMessageText(request.getMessageText().trim());
        }
        if (rfq.getStatus() == RfqStatus.DRAFT) {
            rfq.setStatus(RfqStatus.SENT);
            rfq.setSentAt(OffsetDateTime.now());
        }
        QuotationRequest saved = rfqRepository.save(rfq);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        return toRfqResponse(saved, supplier);
    }

    @Override
    @Transactional
    public RfqResponse closeRfq(UUID rfqId, CloseOrCancelRfqRequest request) {
        QuotationRequest rfq = rfqRepository.findById(rfqId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.RFQ_NOT_FOUND, rfqId));
        if (request != null && request.getVersion() != null && !Objects.equals(rfq.getVersion(), request.getVersion())) {
            throw new AppException(PurchasingErrorCode.RFQ_OPTIMISTIC_LOCK);
        }
        if (rfq.getStatus() != RfqStatus.SENT && rfq.getStatus() != RfqStatus.QUOTED) {
            throw new AppException(PurchasingErrorCode.RFQ_INVALID_STATUS_TRANSITION);
        }
        rfq.setStatus(RfqStatus.CLOSED);
        if (request != null && request.getReason() != null && !request.getReason().isBlank()) {
            rfq.setNote(request.getReason().trim());
        }
        QuotationRequest saved = rfqRepository.save(rfq);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        return toRfqResponse(saved, supplier);
    }

    @Override
    @Transactional
    public RfqResponse cancelRfq(UUID rfqId, CloseOrCancelRfqRequest request) {
        QuotationRequest rfq = rfqRepository.findById(rfqId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.RFQ_NOT_FOUND, rfqId));
        if (request != null && request.getVersion() != null && !Objects.equals(rfq.getVersion(), request.getVersion())) {
            throw new AppException(PurchasingErrorCode.RFQ_OPTIMISTIC_LOCK);
        }
        if (rfq.getStatus() == RfqStatus.CLOSED || rfq.getStatus() == RfqStatus.CANCELLED) {
            throw new AppException(PurchasingErrorCode.RFQ_INVALID_STATUS_TRANSITION);
        }
        rfq.setStatus(RfqStatus.CANCELLED);
        if (request != null && request.getReason() != null && !request.getReason().isBlank()) {
            rfq.setNote(request.getReason().trim());
        }
        QuotationRequest saved = rfqRepository.save(rfq);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);
        return toRfqResponse(saved, supplier);
    }

    @Override
    @Transactional
    public void markQuotedIfSent(UUID rfqId) {
        if (rfqId == null) return;
        rfqRepository.findById(rfqId).ifPresent(rfq -> {
            if (rfq.getStatus() == RfqStatus.SENT || rfq.getStatus() == RfqStatus.DRAFT) {
                rfq.setStatus(RfqStatus.QUOTED);
                rfqRepository.save(rfq);
            }
        });
    }

    @Override
    @Transactional
    public void closeWhenPoConfirmed(UUID rfqId) {
        if (rfqId == null) return;
        rfqRepository.findById(rfqId).ifPresent(rfq -> {
            if (rfq.getStatus() == RfqStatus.QUOTED || rfq.getStatus() == RfqStatus.SENT) {
                rfq.setStatus(RfqStatus.CLOSED);
                rfqRepository.save(rfq);
            }
        });
    }

    private String resolveUserName(UUID userId, Map<UUID, String> cache) {
        if (userId == null) return null;
        return cache.computeIfAbsent(userId, id -> {
            UserSummaryDto user = iamApi.getUserById(id);
            return user != null ? user.fullName() : null;
        });
    }

    private RfqResponse toRfqResponse(QuotationRequest rfq, Supplier supplier) {
        String creatorName = null;
        if (rfq.getCreatedBy() != null) {
            UserSummaryDto creator = iamApi.getUserById(rfq.getCreatedBy());
            creatorName = creator != null ? creator.fullName() : null;
        }
        List<RfqResponse.RfqItemResponse> itemDtos = rfq.getItems().stream()
                .map(it -> RfqResponse.RfqItemResponse.builder()
                        .rfqItemId(it.getRfqItemId())
                        .variantId(it.getVariantId())
                        .sku(it.getSku())
                        .productName(it.getProductName())
                        .unit(it.getUnit())
                        .quantity(it.getQuantity())
                        .note(it.getNote())
                        .sortOrder(it.getSortOrder())
                        .build())
                .toList();

        return RfqResponse.builder()
                .rfqId(rfq.getRfqId())
                .rfqCode(rfq.getRfqCode())
                .supplierId(rfq.getSupplierId())
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .supplierPhone(supplier != null ? supplier.getPhone() : null)
                .status(rfq.getStatus())
                .messageText(rfq.getMessageText())
                .note(rfq.getNote())
                .sentAt(rfq.getSentAt())
                .createdBy(rfq.getCreatedBy())
                .createdByName(creatorName)
                .version(rfq.getVersion())
                .createdAt(rfq.getCreatedAt())
                .updatedAt(rfq.getUpdatedAt())
                .items(itemDtos)
                .build();
    }

    private record ContractVariantOverlay(
            Set<UUID> contractedVariants,
            Map<UUID, BigDecimal> remainingByVariant
    ) {
        static final ContractVariantOverlay EMPTY = new ContractVariantOverlay(Collections.emptySet(), Collections.emptyMap());
    }

    private ContractVariantOverlay buildContractVariantOverlay(UUID supplierId, List<UUID> variantIds) {
        if (supplierContractRepository == null || variantIds == null || variantIds.isEmpty()) {
            return ContractVariantOverlay.EMPTY;
        }
        LocalDate today = LocalDate.now(purchasingClock);
        List<SupplierContract> effectiveContracts = supplierContractRepository.findEffectiveContractsOnDate(supplierId, today);
        if (effectiveContracts.isEmpty()) {
            return ContractVariantOverlay.EMPTY;
        }
        Set<UUID> candidateSet = new HashSet<>(variantIds);
        List<SupplierContract> relevantContracts = effectiveContracts.stream()
                .filter(c -> c.getItems() != null && c.getItems().stream()
                        .anyMatch(it -> candidateSet.contains(it.getVariantId())))
                .toList();
        if (relevantContracts.isEmpty()) {
            return ContractVariantOverlay.EMPTY;
        }

        Map<UUID, ContractUsageQuery.ContractConsumptionSnapshot> snapMap = contractUsageQuery != null
                ? contractUsageQuery.computeConsumptionBatch(relevantContracts)
                : Collections.emptyMap();

        Set<UUID> contracted = new HashSet<>();
        Map<UUID, BigDecimal> remainingByVariant = new HashMap<>();
        for (SupplierContract c : relevantContracts) {
            ContractUsageQuery.ContractConsumptionSnapshot snap = snapMap.get(c.getSupplierContractId());
            for (SupplierContractItem item : c.getItems()) {
                if (!candidateSet.contains(item.getVariantId())) {
                    continue;
                }
                contracted.add(item.getVariantId());
                if (item.getContractQty() != null) {
                    BigDecimal consumed = snap != null
                            ? snap.consumedQtyByVariant().getOrDefault(item.getVariantId(), BigDecimal.ZERO)
                            : BigDecimal.ZERO;
                    BigDecimal rem = item.getContractQty().subtract(consumed).max(BigDecimal.ZERO);
                    remainingByVariant.merge(item.getVariantId(), rem, BigDecimal::add);
                }
            }
        }
        return new ContractVariantOverlay(contracted, remainingByVariant);
    }

    private boolean canViewPurchaseCosts() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_SHOP_OWNER".equals(a.getAuthority())
                        || "ROLE_ACCOUNTANT".equals(a.getAuthority())
                        || "SHOP_OWNER".equals(a.getAuthority())
                        || "ACCOUNTANT".equals(a.getAuthority()));
    }
}
