package com.aquasuite.ims.service.purchasing.impl;

import com.aquasuite.ims.dto.purchasing.request.RestockRequest;
import com.aquasuite.ims.dto.purchasing.response.RestockPreview;
import com.aquasuite.ims.dto.purchasing.response.ReceivableItemView;
import com.aquasuite.ims.dto.purchasing.response.ReceivablePurchaseOrderView;

import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.dto.inventory.response.GoodsReceiptSummaryDto;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.inventory.SupplierProduct;
import com.aquasuite.ims.entity.inventory.SupplierProductId;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.enums.purchasing.StockConditionFilter;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.dto.purchasing.request.CancelPurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.ClosePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.CreatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.PurchaseOrderFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.ReplenishmentCandidateFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.response.LowStockSuggestionResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderReceiptItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderRestockPrefillResponse;
import com.aquasuite.ims.dto.purchasing.response.ReplenishmentCandidateResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierItemOptionResponse;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.service.purchasing.helper.PoCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderPdfService;
import com.aquasuite.ims.service.purchasing.PurchaseOrderService;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.exception.AppException;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.aquasuite.ims.entity.audit.AuditLog;
import com.aquasuite.ims.repository.audit.AuditLogRepository;
import com.aquasuite.ims.service.purchasing.helper.RestockPlanner;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseOrderServiceImpl implements PurchaseOrderService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderItemRepository purchaseOrderItemRepository;
    private final SupplierRepository supplierRepository;
    private final SupplierProductRepository supplierProductRepository;
    private final CatalogLookupService catalogApi;
    private final InventoryService inventoryApi;
    private final IamQueryService iamApi;
    private final PoCodeGenerator poCodeGenerator;
    private final PurchaseOrderCalculator calculator;
    private final PurchaseOrderPdfService pdfService;
    private final AuditLogRepository auditLogs;
    private final ObjectMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public RestockPreview preview(RestockRequest request) {
        Map<UUID, BigDecimal> quantities = new LinkedHashMap<>();
        for (var item : request.items()) {
            if (quantities.put(item.getVariantId(), item.getQuantity()) != null) {
                throw new AppException(PurchasingErrorCode.DUPLICATE_SKU_IN_PO, item.getVariantId());
            }
        }
        var prefill = prepareRestock(List.copyOf(quantities.keySet()), true);
        for (var sku : prefill.getItems()) {
            if (!sku.isActive()) throw new AppException(PurchasingErrorCode.SKU_NOT_ACTIVE, sku.getSku());
            if (!calculator.isValidQuantity(quantities.get(sku.getVariantId()), sku.getUnit())) {
                throw new AppException(PurchasingErrorCode.INVALID_QUANTITY, sku.getSku());
            }
        }
        return RestockPlanner.plan(prefill.getItems(), quantities,
                purchaseOrderItemRepository.latestPurchases(quantities.keySet()));
    }

    @Override
    @Transactional
    public List<PurchaseOrderResponse> createBatch(UUID key, RestockRequest.Batch request) {
        if (key == null) {
            throw new AppException(com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM, "Idempotency-Key");
        }
        UUID actor = Objects.requireNonNull(iamApi.getCurrentUserId());
        UUID receipt = UUID.nameUUIDFromBytes(("po-batch:" + actor + ":" + key)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String hash;
        try {
            hash = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsBytes(request)));
        } catch (java.security.NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
        purchaseOrderRepository.lockTransaction(receipt.toString());
        var previous = auditLogs.findById(receipt);
        if (previous.isPresent()) {
            var logEntry = previous.get();
            if (!actor.equals(logEntry.getUserId()) || !"PO_BATCH".equals(logEntry.getEntityType())
                    || !hash.equals(logEntry.getNewData().get("hash"))) {
                throw new AppException(PurchasingErrorCode.BATCH_CONFLICT);
            }
            return ((List<?>) logEntry.getNewData().get("orders")).stream()
                    .map(id -> getDetail(UUID.fromString(id.toString()))).toList();
        }

        Set<UUID> suppliers = new HashSet<>();
        Set<UUID> variants = new HashSet<>();
        for (var group : request.groups()) {
            if (!suppliers.add(group.getSupplierId()) || group.getWarehouseId() != null
                    || (group.getWarehouseCode() != null && !"WH_MAIN".equals(group.getWarehouseCode()))) {
                throw new AppException(PurchasingErrorCode.INVALID_BATCH);
            }
            for (var item : group.getItems()) {
                if (!variants.add(item.getVariantId()) || variants.size() > 500) {
                    throw new AppException(PurchasingErrorCode.INVALID_BATCH);
                }
            }
        }
        var orders = request.groups().stream().map(this::createDraft).toList();
        // Store only the request digest and order IDs in the same transaction as the drafts.
        var entry = new AuditLog();
        entry.setAuditId(receipt);
        entry.setEntityId(receipt);
        entry.setEntityType("PO_BATCH");
        entry.setAction("CREATE");
        entry.setCreatedAt(Instant.now());
        entry.setUserId(actor);
        entry.setNewData(Map.of("hash", hash, "orders",
                orders.stream().map(o -> o.getPurchaseOrderId().toString()).toList()));
        auditLogs.save(entry);
        return orders;
    }

    @Override
    @Transactional
    public PurchaseOrderResponse createDraft(CreatePurchaseOrderRequest request) {
        log.info("Creating PO Draft for supplier: {}", request.getSupplierId());

        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, request.getSupplierId()));

        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        if (request.getExpectedDate() != null && request.getExpectedDate().isBefore(LocalDate.now())) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Ngày dự kiến nhận không được ở trong quá khứ");
        }

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_ITEMS_EMPTY);
        }

        // Duplicate SKU check
        Set<UUID> seenVariants = new HashSet<>();
        for (CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest item : request.getItems()) {
            if (!seenVariants.add(item.getVariantId())) {
                throw new AppException(PurchasingErrorCode.DUPLICATE_SKU_IN_PO, item.getVariantId());
            }
        }

        List<UUID> variantIds = request.getItems().stream()
                .map(CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest::getVariantId)
                .toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);

        PurchaseOrder po = PurchaseOrder.builder()
                .poCode(poCodeGenerator.generatePoCode())
                .supplierId(supplier.getSupplierId())
                .warehouseId(request.getWarehouseId())
                .warehouseCode(request.getWarehouseCode() != null && !request.getWarehouseCode().isBlank() ? request.getWarehouseCode().trim() : "WH_MAIN")
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(LocalDate.now())
                .expectedDate(request.getExpectedDate())
                .note(request.getNote())
                .totalAmount(BigDecimal.ZERO)
                .createdBy(iamApi.getCurrentUserId())
                .version(0)
                .build();

        int sortOrder = 0;
        for (CreatePurchaseOrderRequest.CreatePurchaseOrderItemRequest itemReq : request.getItems()) {
            CatalogSkuSummaryDto skuDto = skuMap.get(itemReq.getVariantId());
            if (skuDto == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, itemReq.getVariantId());
            }
            if (!"ACTIVE".equalsIgnoreCase(skuDto.status())) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_ACTIVE, skuDto.sku());
            }
            if (!calculator.isValidQuantity(itemReq.getQuantity(), skuDto.unit())) {
                throw new AppException(PurchasingErrorCode.INVALID_QUANTITY, skuDto.sku());
            }

            PurchaseOrderItem item = PurchaseOrderItem.builder()
                    .variantId(skuDto.variantId())
                    .sku(skuDto.sku())
                    .productName(skuDto.productName() != null ? skuDto.productName() : skuDto.variantName())
                    .unit(skuDto.unit() != null ? skuDto.unit() : "cái")
                    .quantityOrdered(itemReq.getQuantity())
                    .quantityReceived(BigDecimal.ZERO)
                    .unitCost(itemReq.getUnitCost())
                    .lineTotal(itemReq.getUnitCost() == null ? null
                            : calculator.calculateLineTotal(itemReq.getQuantity(), itemReq.getUnitCost()))
                    .sortOrder(sortOrder++)
                    .build();

            if (item.getLineTotal() != null) {
                po.setTotalAmount(po.getTotalAmount().add(item.getLineTotal()));
                if (po.getTotalAmount().compareTo(BigDecimal.TEN.pow(13)) >= 0) {
                    throw new AppException(com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                            "Tổng đơn mua phải nhỏ hơn 10.000.000.000.000 đồng");
                }
            }
            po.addItem(item);
        }

        PurchaseOrder savedPo = purchaseOrderRepository.save(po);
        log.info("PO Draft created successfully: {}", savedPo.getPoCode());
        return mapToDetailResponse(savedPo, supplier);
    }

    @Override
    @Transactional(readOnly = true)
    public PurchaseOrderResponse getDetail(UUID purchaseOrderId) {
        PurchaseOrder po = purchaseOrderRepository.findById(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));
        Supplier supplier = supplierRepository.findById(po.getSupplierId()).orElse(null);
        return mapToDetailResponse(po, supplier);
    }

    @Override
    @Transactional
    public PurchaseOrderResponse updateDraft(UUID purchaseOrderId, UpdatePurchaseOrderRequest request) {
        log.info("Updating PO Draft: {}", purchaseOrderId);

        PurchaseOrder po = purchaseOrderRepository.findById(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));

        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.PO_CANNOT_EDIT);
        }

        if (!Objects.equals(po.getVersion(), request.getVersion())) {
            throw new AppException(PurchasingErrorCode.PO_VERSION_CONFLICT);
        }

        Supplier supplier = supplierRepository.findById(po.getSupplierId()).orElse(null);
        if (supplier != null && supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        if (request.getExpectedDate() != null && po.getOrderDate() != null
                && request.getExpectedDate().isBefore(po.getOrderDate())) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Ngày dự kiến nhận không được trước ngày đặt hàng");
        }

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_ITEMS_EMPTY);
        }

        // Duplicate SKU check
        Set<UUID> seenVariants = new HashSet<>();
        for (UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest item : request.getItems()) {
            if (!seenVariants.add(item.getVariantId())) {
                throw new AppException(PurchasingErrorCode.DUPLICATE_SKU_IN_PO, item.getVariantId());
            }
        }

        List<UUID> variantIds = request.getItems().stream()
                .map(UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest::getVariantId)
                .toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);

        Map<UUID, PurchaseOrderItem> existingItemsByVariant = new HashMap<>();
        if (po.getItems() != null) {
            for (PurchaseOrderItem it : po.getItems()) {
                existingItemsByVariant.put(it.getVariantId(), it);
            }
        }

        Set<UUID> updatedVariantIds = new HashSet<>();
        BigDecimal totalAmount = BigDecimal.ZERO;
        int sortOrder = 0;

        for (UpdatePurchaseOrderRequest.UpdatePurchaseOrderItemRequest itemReq : request.getItems()) {
            CatalogSkuSummaryDto skuDto = skuMap.get(itemReq.getVariantId());
            if (skuDto == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, itemReq.getVariantId());
            }
            if (!"ACTIVE".equalsIgnoreCase(skuDto.status())) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_ACTIVE, skuDto.sku());
            }
            if (!calculator.isValidQuantity(itemReq.getQuantity(), skuDto.unit())) {
                throw new AppException(PurchasingErrorCode.INVALID_QUANTITY, skuDto.sku());
            }

            BigDecimal unitCost = itemReq.getUnitCost();
            BigDecimal lineTotal = null;
            if (unitCost != null) {
                if (unitCost.compareTo(BigDecimal.ZERO) < 0) {
                    throw new AppException(PurchasingErrorCode.INVALID_UNIT_COST, skuDto.sku());
                }
                lineTotal = calculator.calculateLineTotal(itemReq.getQuantity(), unitCost);
                totalAmount = totalAmount.add(lineTotal);
            }

            PurchaseOrderItem existingItem = existingItemsByVariant.get(itemReq.getVariantId());
            if (existingItem != null) {
                existingItem.setQuantityOrdered(itemReq.getQuantity());
                existingItem.setUnitCost(unitCost);
                existingItem.setLineTotal(lineTotal);
                existingItem.setSortOrder(sortOrder++);
                existingItem.setSku(skuDto.sku());
                existingItem.setProductName(skuDto.productName() != null ? skuDto.productName() : skuDto.variantName());
                existingItem.setUnit(skuDto.unit() != null ? skuDto.unit() : "cái");
            } else {
                PurchaseOrderItem newItem = PurchaseOrderItem.builder()
                        .variantId(skuDto.variantId())
                        .sku(skuDto.sku())
                        .productName(skuDto.productName() != null ? skuDto.productName() : skuDto.variantName())
                        .unit(skuDto.unit() != null ? skuDto.unit() : "cái")
                        .quantityOrdered(itemReq.getQuantity())
                        .quantityReceived(BigDecimal.ZERO)
                        .unitCost(unitCost)
                        .lineTotal(lineTotal)
                        .sortOrder(sortOrder++)
                        .build();
                po.addItem(newItem);
            }
            updatedVariantIds.add(itemReq.getVariantId());
        }

        if (po.getItems() != null) {
            po.getItems().removeIf(it -> !updatedVariantIds.contains(it.getVariantId()));
        }

        po.setTotalAmount(totalAmount);
        po.setExpectedDate(request.getExpectedDate());
        po.setNote(request.getNote());

        PurchaseOrder updatedPo = purchaseOrderRepository.save(po);
        return mapToDetailResponse(updatedPo, supplier);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PurchaseOrderListItemResponse> listPurchaseOrders(PurchaseOrderFilterRequest filter) {
        com.aquasuite.ims.util.PageableUtils.validateDateRange(filter.getFromDate(), filter.getToDate());
        Specification<PurchaseOrder> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (filter.getSearch() != null && !filter.getSearch().isBlank()) {
                String pattern = "%" + filter.getSearch().trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("poCode")), pattern),
                        cb.like(cb.lower(root.get("note")), pattern)
                ));
            }
            if (filter.getSupplierId() != null) {
                predicates.add(cb.equal(root.get("supplierId"), filter.getSupplierId()));
            }
            if (filter.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), filter.getStatus()));
            }
            if (filter.getFromDate() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("orderDate"), filter.getFromDate()));
            }
            if (filter.getToDate() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("orderDate"), filter.getToDate()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        String sortBy = filter.getSortBy() != null && !filter.getSortBy().isBlank() ? filter.getSortBy().trim() : "createdAt";
        if (!Set.of("createdAt", "updatedAt", "orderDate", "expectedDate", "poCode", "totalAmount", "status")
                .contains(sortBy)) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Trường sắp xếp không hợp lệ: " + sortBy);
        }
        String rawDir = filter.getSortDirection();
        if (rawDir != null && !rawDir.isBlank()
                && !"ASC".equalsIgnoreCase(rawDir.trim())
                && !"DESC".equalsIgnoreCase(rawDir.trim())) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Hướng sắp xếp không hợp lệ: " + rawDir);
        }
        Sort.Direction direction = rawDir != null && "ASC".equalsIgnoreCase(rawDir.trim())
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        Pageable pageable = com.aquasuite.ims.util.PageableUtils.createPageable(
                filter.getPage() != null ? filter.getPage() : 0,
                filter.getSize() != null ? filter.getSize() : 10,
                Sort.by(direction, sortBy));

        Page<PurchaseOrder> page = purchaseOrderRepository.findAll(spec, pageable);

        Set<UUID> supplierIds = page.getContent().stream()
                .map(PurchaseOrder::getSupplierId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Supplier> supplierMap = supplierRepository.findAllById(supplierIds).stream()
                .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity(), (a, b) -> a));

        Set<UUID> userIds = page.getContent().stream()
                .map(PurchaseOrder::getCreatedBy)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> userNameMap = new HashMap<>();
        for (UUID uid : userIds) {
            userNameMap.put(uid, getUserNameSafely(uid));
        }

        return PageResponse.from(page, po -> {
            Supplier supp = supplierMap.get(po.getSupplierId());
            return PurchaseOrderListItemResponse.builder()
                    .purchaseOrderId(po.getPurchaseOrderId())
                    .poCode(po.getPoCode())
                    .supplierId(po.getSupplierId())
                    .supplierName(supp != null ? supp.getSupplierName() : null)
                    .supplierCode(supp != null ? supp.getSupplierCode() : null)
                    .warehouseCode(po.getWarehouseCode())
                    .status(po.getStatus())
                    .orderDate(po.getOrderDate())
                    .expectedDate(po.getExpectedDate())
                    .totalAmount(po.getTotalAmount())
                    .totalItems(po.getItems() != null ? po.getItems().size() : 0)
                    .createdByName(userNameMap.get(po.getCreatedBy()))
                    .createdAt(po.getCreatedAt())
                    .build();
        });
    }

    @Override
    @Transactional
    public PurchaseOrderResponse confirmPurchaseOrder(UUID purchaseOrderId, List<UUID> approvedProductIds) {
        log.info("Confirming PO: {}", purchaseOrderId);

        PurchaseOrder po = purchaseOrderRepository.findById(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));

        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.PO_CANNOT_CONFIRM_STATUS);
        }

        Supplier supplier = supplierRepository.findById(po.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, po.getSupplierId()));

        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        if (po.getItems() == null || po.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_ITEMS_EMPTY);
        }

        List<UUID> variantIds = po.getItems().stream().map(PurchaseOrderItem::getVariantId).toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);

        BigDecimal totalAmount = BigDecimal.ZERO;
        for (PurchaseOrderItem item : po.getItems()) {
            if (item.getUnitCost() == null || item.getUnitCost().compareTo(BigDecimal.ZERO) < 0) {
                throw new AppException(PurchasingErrorCode.PO_CONFIRM_MISSING_PRICE, item.getSku());
            }
            CatalogSkuSummaryDto skuDto = skuMap.get(item.getVariantId());
            if (skuDto == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, item.getVariantId());
            }
            if (!"ACTIVE".equalsIgnoreCase(skuDto.status())) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_ACTIVE, item.getSku());
            }

            BigDecimal lineTotal = calculator.calculateLineTotal(item.getQuantityOrdered(), item.getUnitCost());
            item.setLineTotal(lineTotal);
            totalAmount = totalAmount.add(lineTotal);
        }

        Set<UUID> linked = supplierProductRepository.findByIdSupplierId(po.getSupplierId()).stream()
                .map(link -> link.getId().getProductId()).collect(Collectors.toSet());
        for (var sku : skuMap.values()) {
            if (sku.productId() != null && !linked.contains(sku.productId())
                    && !approvedProductIds.contains(sku.productId())) {
                throw new AppException(PurchasingErrorCode.APPROVAL_REQUIRED, sku.productId());
            }
        }
        po.setTotalAmount(totalAmount);
        po.setStatus(PurchaseOrderStatus.CONFIRMED);
        po.setConfirmedBy(iamApi.getCurrentUserId());
        po.setConfirmedAt(OffsetDateTime.now());

        PurchaseOrder confirmedPo = purchaseOrderRepository.save(po);
        syncSupplierProductsFromConfirmedPo(po.getSupplierId(), po.getItems(), skuMap);
        log.info("PO confirmed successfully: {}", confirmedPo.getPoCode());
        return mapToDetailResponse(confirmedPo, supplier);
    }

    private void syncSupplierProductsFromConfirmedPo(
            UUID supplierId,
            List<PurchaseOrderItem> items,
            Map<UUID, CatalogSkuSummaryDto> skuMap) {
        if (supplierId == null || items == null || items.isEmpty() || skuMap == null) {
            return;
        }
        Set<UUID> processedProductIds = new HashSet<>();
        for (PurchaseOrderItem item : items) {
            CatalogSkuSummaryDto skuDto = skuMap.get(item.getVariantId());
            if (skuDto == null || skuDto.productId() == null || !processedProductIds.add(skuDto.productId())) {
                continue;
            }
            SupplierProductId id = SupplierProductId.builder()
                    .supplierId(supplierId)
                    .productId(skuDto.productId())
                    .build();
            SupplierProduct supplierProduct = supplierProductRepository
                    .findByIdSupplierIdAndIdProductId(supplierId, skuDto.productId())
                    .orElseGet(() -> SupplierProduct.builder()
                            .id(id)
                            .supplierSku(item.getSku())
                            .createdAt(Instant.now())
                            .build());
            if (item.getUnitCost() != null) {
                supplierProduct.setLastSupplyPrice(item.getUnitCost());
            }
            if (supplierProduct.getSupplierSku() == null && item.getSku() != null) {
                supplierProduct.setSupplierSku(item.getSku());
            }
            supplierProductRepository.save(supplierProduct);
        }
    }

    @Override
    @Transactional
    public PurchaseOrderResponse cancelPurchaseOrder(UUID purchaseOrderId, CancelPurchaseOrderRequest request) {
        log.info("Cancelling PO: {}", purchaseOrderId);

        if (request.getCancelReason() == null || request.getCancelReason().isBlank()) {
            throw new AppException(PurchasingErrorCode.CANCEL_REASON_REQUIRED);
        }

        // Khóa dòng PO để tuần tự hóa với nhập kho (UC-32): không hủy chen giữa một phiếu đang ghi.
        PurchaseOrder po = purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));

        if (po.getStatus() != PurchaseOrderStatus.DRAFT && po.getStatus() != PurchaseOrderStatus.CONFIRMED) {
            throw new AppException(PurchasingErrorCode.PO_CANNOT_CANCEL_STATUS);
        }

        if (po.getStatus() == PurchaseOrderStatus.CONFIRMED) {
            if (inventoryApi.hasConfirmedGoodsReceipt(purchaseOrderId) || inventoryApi.hasDraftGoodsReceipt(purchaseOrderId)) {
                throw new AppException(PurchasingErrorCode.PO_CANNOT_CANCEL_RECEIPT_EXISTS);
            }
        }

        po.setStatus(PurchaseOrderStatus.CANCELLED);
        po.setCancelledBy(iamApi.getCurrentUserId());
        po.setCancelledAt(OffsetDateTime.now());
        po.setCancelReason(request.getCancelReason().trim());

        PurchaseOrder cancelledPo = purchaseOrderRepository.save(po);
        Supplier supplier = supplierRepository.findById(po.getSupplierId()).orElse(null);
        return mapToDetailResponse(cancelledPo, supplier);
    }

    @Override
    @Transactional
    public PurchaseOrderResponse closePurchaseOrder(UUID purchaseOrderId, ClosePurchaseOrderRequest request) {
        log.info("Closing PO: {}", purchaseOrderId);

        if (request.getCloseReason() == null || request.getCloseReason().isBlank()) {
            throw new AppException(PurchasingErrorCode.CLOSE_REASON_REQUIRED);
        }

        // Khóa dòng PO để tuần tự hóa với nhập kho (UC-32): không đóng thiếu chen giữa một phiếu đang ghi.
        PurchaseOrder po = purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));

        if (po.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
            throw new AppException(PurchasingErrorCode.PO_CANNOT_CLOSE_STATUS);
        }

        if (inventoryApi.hasDraftGoodsReceipt(purchaseOrderId)) {
            throw new AppException(PurchasingErrorCode.PO_CANNOT_CLOSE_DRAFT_RECEIPT);
        }

        po.setStatus(PurchaseOrderStatus.COMPLETED);
        po.setClosedBy(iamApi.getCurrentUserId());
        po.setClosedAt(OffsetDateTime.now());
        po.setCloseReason(request.getCloseReason().trim());

        PurchaseOrder closedPo = purchaseOrderRepository.save(po);
        Supplier supplier = supplierRepository.findById(po.getSupplierId()).orElse(null);
        return mapToDetailResponse(closedPo, supplier);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportPdf(UUID purchaseOrderId) {
        PurchaseOrderResponse po = getDetail(purchaseOrderId);
        return pdfService.generatePdf(po);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LowStockSuggestionResponse> getLowStockSuggestions(UUID supplierId) {
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, supplierId));

        List<SupplierProduct> supplierProducts = supplierProductRepository.findByIdSupplierId(supplierId);
        if (supplierProducts.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, BigDecimal> lastSupplyPricesByProductId = supplierProducts.stream()
                .filter(sp -> sp.getLastSupplyPrice() != null)
                .collect(Collectors.toMap(sp -> sp.getId().getProductId(), SupplierProduct::getLastSupplyPrice, (a, b) -> a));

        List<UUID> productIds = supplierProducts.stream()
                .map(sp -> sp.getId().getProductId())
                .toList();

        List<CatalogSkuSummaryDto> skus = catalogApi.getSkusByProductIds(productIds);
        if (skus == null || skus.isEmpty()) {
            return Collections.emptyList();
        }

        List<UUID> variantIds = skus.stream().map(CatalogSkuSummaryDto::variantId).toList();
        Map<UUID, StockSummaryDto> stockMap = inventoryApi.getStockSummaries(variantIds);
        Map<UUID, BigDecimal> incomingMap = getIncomingStockQtyMap(variantIds);

        List<LowStockSuggestionResponse> results = new ArrayList<>();
        for (CatalogSkuSummaryDto sku : skus) {
            StockSummaryDto stock = stockMap.get(sku.variantId());
            if (stock == null) continue;

            BigDecimal availableQty = stock.availableQty() != null ? stock.availableQty() : BigDecimal.ZERO;
            BigDecimal minimumQty = stock.minimumQty() != null ? stock.minimumQty() : BigDecimal.ZERO;
            BigDecimal maximumQty = stock.maximumQty();

            if (matchesStockCondition(StockConditionFilter.LOW_STOCK, availableQty, minimumQty, null)) {
                BigDecimal incoming = incomingMap.getOrDefault(sku.variantId(), BigDecimal.ZERO);
                BigDecimal proposedQty = computePrefillSuggestedQty(availableQty, minimumQty, maximumQty, incoming, sku.unit()).suggestedQty();
                if (proposedQty == null) {
                    continue;
                }

                results.add(LowStockSuggestionResponse.builder()
                        .variantId(sku.variantId())
                        .sku(sku.sku())
                        .productName(sku.productName() != null ? sku.productName() : sku.variantName())
                        .unit(sku.unit() != null ? sku.unit() : "cái")
                        .onHandQty(stock.onHandQty())
                        .availableQty(availableQty)
                        .minimumQty(minimumQty)
                        .maximumQty(maximumQty)
                        .incomingQty(incoming)
                        .suggestedQty(proposedQty)
                        .lastSupplyPrice(lastSupplyPricesByProductId.get(sku.productId()))
                        .build());
            }
        }

        return results;
    }

    @Override
    @Transactional(readOnly = true)
    public PurchaseOrderRestockPrefillResponse getRestockPrefill(List<UUID> variantIds) {
        return prepareRestock(variantIds, false);
    }

    private PurchaseOrderRestockPrefillResponse prepareRestock(List<UUID> variantIds, boolean preview) {
        if (variantIds == null || variantIds.isEmpty()) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Danh sách SKU cần tạo đơn mua hàng không được để trống");
        }

        List<UUID> uniqueVariantIds = new ArrayList<>(new LinkedHashSet<>(
                variantIds.stream().filter(Objects::nonNull).toList()));
        if (uniqueVariantIds.isEmpty()) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Danh sách SKU cần tạo đơn mua hàng không được để trống");
        }
        if (uniqueVariantIds.size() > 500) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Tối đa 500 SKU mỗi lần tạo đơn mua hàng");
        }

        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(uniqueVariantIds);
        for (UUID variantId : uniqueVariantIds) {
            if (!skuMap.containsKey(variantId)) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, variantId);
            }
        }

        Map<UUID, StockSummaryDto> stockMap = inventoryApi.getStockSummaries(uniqueVariantIds);
        Map<UUID, BigDecimal> incomingMap = getIncomingStockQtyMap(uniqueVariantIds);

        Set<UUID> productIds = uniqueVariantIds.stream()
                .map(skuMap::get)
                .map(CatalogSkuSummaryDto::productId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Set<UUID> singleVariants = preview ? catalogApi.singleVariantProducts(productIds) : Set.of();
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean showCost = preview && auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> Set.of("ROLE_SHOP_OWNER", "ROLE_ACCOUNTANT").contains(a.getAuthority()));
        List<SupplierProduct> supplierProducts = productIds.isEmpty()
                ? Collections.emptyList()
                : supplierProductRepository.findByIdProductIdIn(productIds);

        Set<UUID> linkedSupplierIds = supplierProducts.stream()
                .map(sp -> sp.getId().getSupplierId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<UUID, Supplier> activeSuppliersById = linkedSupplierIds.isEmpty()
                ? Collections.emptyMap()
                : supplierRepository.findAllById(linkedSupplierIds).stream()
                        .filter(s -> s.getStatus() == SupplierStatus.ACTIVE)
                        .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity(), (a, b) -> a));

        Map<UUID, List<SupplierProduct>> activeLinksByProductId = new HashMap<>();
        for (SupplierProduct sp : supplierProducts) {
            UUID sId = sp.getId().getSupplierId();
            if (activeSuppliersById.containsKey(sId)) {
                activeLinksByProductId
                        .computeIfAbsent(sp.getId().getProductId(), k -> new ArrayList<>())
                        .add(sp);
            }
        }

        Comparator<SupplierProduct> supplierLinkComparator = Comparator
                .comparing(SupplierProduct::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(sp -> {
                    Supplier supp = activeSuppliersById.get(sp.getId().getSupplierId());
                    return supp != null && supp.getSupplierCode() != null ? supp.getSupplierCode() : "";
                }, String.CASE_INSENSITIVE_ORDER);

        activeLinksByProductId.values().forEach(list -> list.sort(supplierLinkComparator));

        Map<UUID, Integer> supplierMatchedSkuCounts = new HashMap<>();
        Map<UUID, Instant> supplierLatestLinkTime = new HashMap<>();
        for (UUID variantId : uniqueVariantIds) {
            CatalogSkuSummaryDto sku = skuMap.get(variantId);
            if (sku.productId() == null) {
                continue;
            }
            List<SupplierProduct> links = activeLinksByProductId.getOrDefault(sku.productId(), Collections.emptyList());
            for (SupplierProduct link : links) {
                UUID sId = link.getId().getSupplierId();
                supplierMatchedSkuCounts.merge(sId, 1, Integer::sum);
                if (link.getCreatedAt() != null) {
                    supplierLatestLinkTime.merge(sId, link.getCreatedAt(), (a, b) -> a.isAfter(b) ? a : b);
                }
            }
        }

        int totalSelected = uniqueVariantIds.size();
        List<PurchaseOrderRestockPrefillResponse.CandidateSupplier> candidateSuppliers = supplierMatchedSkuCounts.entrySet().stream()
                .sorted((e1, e2) -> {
                    int byCount = Integer.compare(e2.getValue(), e1.getValue());
                    if (byCount != 0) return byCount;
                    Instant t1 = supplierLatestLinkTime.get(e1.getKey());
                    Instant t2 = supplierLatestLinkTime.get(e2.getKey());
                    int byTime = Comparator.<Instant>nullsLast(Comparator.reverseOrder()).compare(t1, t2);
                    if (byTime != 0) return byTime;
                    Supplier s1 = activeSuppliersById.get(e1.getKey());
                    Supplier s2 = activeSuppliersById.get(e2.getKey());
                    String c1 = s1 != null && s1.getSupplierCode() != null ? s1.getSupplierCode() : "";
                    String c2 = s2 != null && s2.getSupplierCode() != null ? s2.getSupplierCode() : "";
                    return c1.compareToIgnoreCase(c2);
                })
                .map(entry -> {
                    Supplier supp = activeSuppliersById.get(entry.getKey());
                    return PurchaseOrderRestockPrefillResponse.CandidateSupplier.builder()
                            .supplierId(supp.getSupplierId())
                            .supplierCode(supp.getSupplierCode())
                            .supplierName(supp.getSupplierName())
                            .matchedSkuCount(entry.getValue())
                            .suppliesAllSelected(entry.getValue() == totalSelected)
                            .build();
                })
                .toList();

        UUID preferredSupplierId = resolvePreferredSupplierId(candidateSuppliers, totalSelected);

        List<PurchaseOrderRestockPrefillResponse.PrefillItem> items = new ArrayList<>(totalSelected);
        for (UUID variantId : uniqueVariantIds) {
            CatalogSkuSummaryDto sku = skuMap.get(variantId);
            StockSummaryDto stock = stockMap.get(variantId);

            BigDecimal onHandQty = stock != null && stock.onHandQty() != null ? stock.onHandQty() : BigDecimal.ZERO;
            BigDecimal reservedQty = stock != null && stock.reservedQty() != null ? stock.reservedQty() : BigDecimal.ZERO;
            BigDecimal availableQty = stock != null && stock.availableQty() != null
                    ? stock.availableQty()
                    : onHandQty.subtract(reservedQty);
            BigDecimal minimumQty = stock != null && stock.minimumQty() != null ? stock.minimumQty() : BigDecimal.ZERO;
            BigDecimal maximumQty = stock != null ? stock.maximumQty() : null;
            BigDecimal incomingQty = incomingMap.getOrDefault(variantId, BigDecimal.ZERO);

            String unit = sku.unit() != null ? sku.unit() : "cái";
            PrefillQtyResult qtyResult = computePrefillSuggestedQty(availableQty, minimumQty, maximumQty, incomingQty, unit);

            List<SupplierProduct> links = sku.productId() != null
                    ? activeLinksByProductId.getOrDefault(sku.productId(), Collections.emptyList())
                    : Collections.emptyList();

            List<PurchaseOrderRestockPrefillResponse.ItemSupplierOption> itemSuppliers = links.stream()
                    .map(link -> {
                        Supplier supp = activeSuppliersById.get(link.getId().getSupplierId());
                        return PurchaseOrderRestockPrefillResponse.ItemSupplierOption.builder()
                                .supplierId(supp.getSupplierId())
                                .supplierCode(supp.getSupplierCode())
                                .supplierName(supp.getSupplierName())
                                .lastSupplyPrice(link.getLastSupplyPrice())
                                .build();
                    })
                    .toList();

            BigDecimal lastSupplyPrice = resolveLastSupplyPrice(itemSuppliers, preferredSupplierId);

            items.add(PurchaseOrderRestockPrefillResponse.PrefillItem.builder()
                    .singleVariant(sku.productId() != null && singleVariants.contains(sku.productId()))
                    .referenceCost(showCost ? sku.costPrice() : null)
                    .productId(sku.productId())
                    .variantId(sku.variantId())
                    .sku(sku.sku())
                    .productName(sku.productName() != null ? sku.productName() : sku.variantName())
                    .unit(unit)
                    .active("ACTIVE".equalsIgnoreCase(sku.status()))
                    .onHandQty(onHandQty)
                    .reservedQty(reservedQty)
                    .availableQty(availableQty)
                    .minimumQty(minimumQty)
                    .maximumQty(maximumQty)
                    .incomingQty(incomingQty)
                    .suggestedQty(qtyResult.suggestedQty())
                    .alreadyCoveredByIncoming(qtyResult.alreadyCoveredByIncoming())
                    .lastSupplyPrice(lastSupplyPrice)
                    .supplierOptions(itemSuppliers)
                    .build());
        }

        return PurchaseOrderRestockPrefillResponse.builder()
                .preferredSupplierId(preferredSupplierId)
                .candidateSuppliers(candidateSuppliers)
                .items(items)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ReplenishmentCandidateResponse> getReplenishmentCandidates(
            ReplenishmentCandidateFilterRequest filter) {
        UUID supplierId = filter != null ? filter.getSupplierId() : null;
        UUID categoryId = filter != null ? filter.getCategoryId() : null;
        StockConditionFilter condition = filter != null && filter.getStockCondition() != null
                ? filter.getStockCondition()
                : StockConditionFilter.LOW_STOCK;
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
        if (allSkus == null || allSkus.isEmpty()) {
            return PageResponse.of(Collections.emptyList(), 0, 25, 0, 0);
        }

        List<CatalogSkuSummaryDto> preFiltered = allSkus.stream()
                .filter(sku -> supplierId == null || includeUnlinked
                        || (sku.productId() != null && supplierProductIds.contains(sku.productId())))
                .filter(sku -> matchesCandidateKeyword(sku, keyword))
                .toList();
        if (preFiltered.isEmpty()) {
            return PageResponse.of(Collections.emptyList(), 0, 25, 0, 0);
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

        int page = Math.max(0, filter != null ? filter.getPage() : 0);
        int size = filter != null && filter.getSize() > 0 ? Math.min(filter.getSize(), 200) : 25;
        if (categoryFiltered.isEmpty()) {
            return PageResponse.of(Collections.emptyList(), page, size, 0, 0);
        }

        Map<UUID, String> categoryNameMap = catalogApi.getActiveCategories().stream()
                .collect(Collectors.toMap(
                        CatalogCategorySummaryDto::categoryId,
                        CatalogCategorySummaryDto::categoryName,
                        (a, b) -> a));

        List<UUID> variantIds = categoryFiltered.stream().map(CatalogSkuSummaryDto::variantId).toList();
        Map<UUID, StockSummaryDto> stockMap = inventoryApi.getStockSummaries(variantIds);
        Map<UUID, BigDecimal> incomingMap = getIncomingStockQtyMap(variantIds);

        List<ReplenishmentCandidateResponse> filtered = new ArrayList<>();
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
            String unit = (sku.unit() != null && !sku.unit().isBlank()) ? sku.unit() : "cái";
            PrefillQtyResult qtyResult = computePrefillSuggestedQty(available, minimum, maximum, incoming, unit);

            UUID resolvedCategoryId = sku.productId() != null ? productCategoryMap.get(sku.productId()) : null;
            String resolvedCategoryName = resolvedCategoryId != null ? categoryNameMap.get(resolvedCategoryId) : null;

            filtered.add(ReplenishmentCandidateResponse.builder()
                    .variantId(sku.variantId())
                    .productId(sku.productId())
                    .sku(sku.sku())
                    .variantName(sku.variantName())
                    .productName(sku.productName() != null ? sku.productName() : sku.variantName())
                    .categoryId(resolvedCategoryId)
                    .categoryName(resolvedCategoryName)
                    .unit(unit)
                    .onHandQty(onHand)
                    .reservedQty(reserved)
                    .availableQty(available)
                    .minimumQty(minimum)
                    .maximumQty(maximum)
                    .incomingQty(incoming)
                    .suggestedQty(qtyResult.suggestedQty())
                    .linkedToSupplier(supplierId != null && sku.productId() != null
                            && supplierProductIds.contains(sku.productId()))
                    .coveredByIncoming(qtyResult.alreadyCoveredByIncoming())
                    .build());
        }

        filtered.sort(Comparator
                .comparing((ReplenishmentCandidateResponse c) -> c.availableQty().compareTo(BigDecimal.ZERO) <= 0 ? 0 : 1)
                .thenComparing(ReplenishmentCandidateResponse::availableQty)
                .thenComparing(c -> c.sku() != null ? c.sku() : "", String.CASE_INSENSITIVE_ORDER));

        int from = Math.min(page * size, filtered.size());
        int to = Math.min(from + size, filtered.size());
        int totalPages = filtered.isEmpty() ? 0 : (int) Math.ceil((double) filtered.size() / size);
        return PageResponse.of(filtered.subList(from, to), page, size, filtered.size(), totalPages);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogCategorySummaryDto> getReplenishmentCategories() {
        return catalogApi.getActiveCategories();
    }

    private boolean matchesCandidateKeyword(CatalogSkuSummaryDto sku, String keyword) {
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

    private UUID resolvePreferredSupplierId(
            List<PurchaseOrderRestockPrefillResponse.CandidateSupplier> candidateSuppliers,
            int totalSelected) {
        if (candidateSuppliers.isEmpty()) {
            return null;
        }
        if (totalSelected == 1) {
            return candidateSuppliers.get(0).getSupplierId();
        }
        return candidateSuppliers.stream()
                .filter(PurchaseOrderRestockPrefillResponse.CandidateSupplier::isSuppliesAllSelected)
                .map(PurchaseOrderRestockPrefillResponse.CandidateSupplier::getSupplierId)
                .findFirst()
                .orElse(null);
    }

    private BigDecimal resolveLastSupplyPrice(
            List<PurchaseOrderRestockPrefillResponse.ItemSupplierOption> itemSuppliers,
            UUID preferredSupplierId) {
        if (itemSuppliers.isEmpty()) {
            return null;
        }
        if (preferredSupplierId != null) {
            for (PurchaseOrderRestockPrefillResponse.ItemSupplierOption option : itemSuppliers) {
                if (preferredSupplierId.equals(option.getSupplierId())) {
                    return option.getLastSupplyPrice();
                }
            }
        }
        return itemSuppliers.size() == 1 ? itemSuppliers.get(0).getLastSupplyPrice() : null;
    }

    private PrefillQtyResult computePrefillSuggestedQty(
            BigDecimal availableQty,
            BigDecimal minimumQty,
            BigDecimal maximumQty,
            BigDecimal incomingQty,
            String unit) {
        if (maximumQty != null && maximumQty.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal rawNeeded = maximumQty.subtract(availableQty).subtract(incomingQty);
            if (rawNeeded.compareTo(BigDecimal.ZERO) > 0) {
                return new PrefillQtyResult(normalizeQuantityForUnit(rawNeeded, unit), false);
            }
            boolean coveredByIncoming = incomingQty.compareTo(BigDecimal.ZERO) > 0
                    && maximumQty.subtract(availableQty).compareTo(BigDecimal.ZERO) > 0;
            return new PrefillQtyResult(BigDecimal.ZERO, coveredByIncoming);
        }

        if (minimumQty.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal projected = availableQty.add(incomingQty);
            BigDecimal deficit = minimumQty.subtract(projected);
            if (deficit.compareTo(BigDecimal.ZERO) > 0) {
                return new PrefillQtyResult(normalizeQuantityForUnit(deficit, unit), false);
            }
            boolean coveredByIncoming = incomingQty.compareTo(BigDecimal.ZERO) > 0
                    && availableQty.compareTo(minimumQty) <= 0
                    && projected.compareTo(minimumQty) >= 0;
            return new PrefillQtyResult(BigDecimal.ZERO, coveredByIncoming);
        }

        boolean coveredByIncoming = availableQty.compareTo(BigDecimal.ZERO) <= 0
                && incomingQty.compareTo(BigDecimal.ZERO) > 0;
        return new PrefillQtyResult(BigDecimal.ZERO, coveredByIncoming);
    }

    private BigDecimal normalizeQuantityForUnit(BigDecimal qty, String unit) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ONE;
        }
        if (calculator.isValidQuantity(qty, unit)) {
            return qty;
        }
        BigDecimal rounded2 = qty.setScale(2, RoundingMode.CEILING);
        if (calculator.isValidQuantity(rounded2, unit)) {
            return rounded2;
        }
        BigDecimal roundedInt = qty.setScale(0, RoundingMode.CEILING);
        return roundedInt.compareTo(BigDecimal.ZERO) > 0 ? roundedInt : BigDecimal.ONE;
    }

    private record PrefillQtyResult(BigDecimal suggestedQty, boolean alreadyCoveredByIncoming) {}

    @Override
    @Transactional(readOnly = true)
    public List<SupplierItemOptionResponse> getSupplierItems(UUID supplierId, boolean all) {
        return getSupplierItems(supplierId, all, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierItemOptionResponse> getSupplierItems(UUID supplierId, boolean all, String keyword) {
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, supplierId));

        List<SupplierProduct> supplierProducts = supplierProductRepository.findByIdSupplierId(supplierId);
        Map<UUID, BigDecimal> lastPriceMap = supplierProducts.stream()
                .filter(sp -> sp.getLastSupplyPrice() != null)
                .collect(Collectors.toMap(sp -> sp.getId().getProductId(), SupplierProduct::getLastSupplyPrice, (a, b) -> a));

        Set<UUID> suppliedProductIds = supplierProducts.stream()
                .map(sp -> sp.getId().getProductId())
                .collect(Collectors.toSet());

        String normalizedKeyword = keyword != null && !keyword.isBlank()
                ? keyword.trim().toLowerCase(Locale.ROOT)
                : null;

        if (!all) {
            if (suppliedProductIds.isEmpty()) {
                return Collections.emptyList();
            }
            List<CatalogSkuSummaryDto> skus = catalogApi.getSkusByProductIds(suppliedProductIds);
            return skus.stream()
                    .filter(sku -> matchesKeyword(sku, normalizedKeyword))
                    .map(sku -> SupplierItemOptionResponse.builder()
                            .variantId(sku.variantId())
                            .sku(sku.sku())
                            .productName(sku.productName() != null ? sku.productName() : sku.variantName())
                            .unit(sku.unit())
                            .lastSupplyPrice(lastPriceMap.get(sku.productId()))
                            .suppliedBySupplier(true)
                            .build())
                    .toList();
        } else {
            List<CatalogSkuSummaryDto> allSkus = catalogApi.getAllActiveSkus();
            return allSkus.stream()
                    .filter(sku -> matchesKeyword(sku, normalizedKeyword))
                    .map(sku -> SupplierItemOptionResponse.builder()
                            .variantId(sku.variantId())
                            .sku(sku.sku())
                            .productName(sku.productName() != null ? sku.productName() : sku.variantName())
                            .unit(sku.unit())
                            .lastSupplyPrice(lastPriceMap.get(sku.productId()))
                            .suppliedBySupplier(suppliedProductIds.contains(sku.productId()))
                            .build())
                    .toList();
        }
    }

    private boolean matchesKeyword(CatalogSkuSummaryDto sku, String lowerKeyword) {
        if (lowerKeyword == null) {
            return true;
        }
        return (sku.sku() != null && sku.sku().toLowerCase(Locale.ROOT).contains(lowerKeyword))
                || (sku.productName() != null && sku.productName().toLowerCase(Locale.ROOT).contains(lowerKeyword))
                || (sku.variantName() != null && sku.variantName().toLowerCase(Locale.ROOT).contains(lowerKeyword));
    }

        @Override
    @Transactional(readOnly = true)
    public List<com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse> getActiveSuppliers() {
        return supplierRepository.findAll().stream()
                .filter(s -> s.getStatus() == SupplierStatus.ACTIVE)
                .map(s -> com.aquasuite.ims.dto.purchasing.response.SupplierOptionResponse.builder()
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

    private PurchaseOrderResponse mapToDetailResponse(PurchaseOrder po, Supplier supplier) {
        List<UUID> variantIds = po.getItems() != null
                ? po.getItems().stream().map(PurchaseOrderItem::getVariantId).toList()
                : Collections.emptyList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = variantIds.isEmpty() ? Collections.emptyMap() : catalogApi.getSkuSummaries(variantIds);

        List<SupplierProduct> supplierProducts = supplierProductRepository.findByIdSupplierId(po.getSupplierId());
        Map<UUID, SupplierProduct> links = supplierProducts.stream()
                .collect(Collectors.toMap(sp -> sp.getId().getProductId(), Function.identity()));

        List<PurchaseOrderItemResponse> itemResponses = new ArrayList<>();
        if (po.getItems() != null) {
            for (PurchaseOrderItem item : po.getItems()) {
                CatalogSkuSummaryDto skuDto = skuMap.get(item.getVariantId());
                UUID productId = skuDto != null ? skuDto.productId() : null;

                itemResponses.add(PurchaseOrderItemResponse.builder()
                        .poItemId(item.getPurchaseOrderItemId())
                        .variantId(item.getVariantId())
                        .sku(item.getSku())
                        .productName(item.getProductName())
                        .unit(item.getUnit())
                        .quantity(item.getQuantityOrdered())
                        .receivedQty(item.getQuantityReceived())
                        .remainingQty(item.getRemainingQty())
                        .unitCost(item.getUnitCost())
                        .lineTotal(item.getLineTotal())
                        .sortOrder(item.getSortOrder())
                        .productId(productId)
                        .linkedToSupplier(links.containsKey(productId))
                        .lastSupplyPrice(Optional.ofNullable(links.get(productId))
                                .map(SupplierProduct::getLastSupplyPrice).orElse(null))
                        .build());
            }
        }

        List<PurchaseOrderReceiptItemResponse> receiptResponses = new ArrayList<>();
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            List<GoodsReceiptSummaryDto> receipts = inventoryApi.getReceiptsByPurchaseOrderId(po.getPurchaseOrderId());
            for (GoodsReceiptSummaryDto gr : receipts) {
                receiptResponses.add(PurchaseOrderReceiptItemResponse.builder()
                        .goodsReceiptId(gr.goodsReceiptId())
                        .receiptCode(gr.receiptCode())
                        .status(gr.status())
                        .receiptDate(gr.receiptDate())
                        .supplierInvoiceNo(gr.supplierInvoiceNo())
                        .totalAmount(gr.totalAmount())
                        .confirmedAt(gr.confirmedAt())
                        .build());
            }
        }

        return PurchaseOrderResponse.builder()
                .purchaseOrderId(po.getPurchaseOrderId())
                .poCode(po.getPoCode())
                .supplierId(po.getSupplierId())
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierPhone(supplier != null ? supplier.getPhone() : null)
                .supplierAddress(supplier != null ? supplier.getAddress() : null)
                .supplierTaxCode(supplier != null ? supplier.getTaxCode() : null)
                .supplierEmail(supplier != null ? supplier.getEmail() : null)
                .warehouseId(po.getWarehouseId())
                .warehouseCode(po.getWarehouseCode())
                .status(po.getStatus())
                .orderDate(po.getOrderDate())
                .expectedDate(po.getExpectedDate())
                .totalAmount(po.getTotalAmount())
                .note(po.getNote())
                .createdBy(po.getCreatedBy())
                .createdByName(getUserNameSafely(po.getCreatedBy()))
                .confirmedBy(po.getConfirmedBy())
                .confirmedByName(getUserNameSafely(po.getConfirmedBy()))
                .confirmedAt(po.getConfirmedAt())
                .cancelledBy(po.getCancelledBy())
                .cancelledByName(getUserNameSafely(po.getCancelledBy()))
                .cancelledAt(po.getCancelledAt())
                .cancelReason(po.getCancelReason())
                .closedBy(po.getClosedBy())
                .closedByName(getUserNameSafely(po.getClosedBy()))
                .closedAt(po.getClosedAt())
                .closeReason(po.getCloseReason())
                .version(po.getVersion())
                .createdAt(po.getCreatedAt())
                .updatedAt(po.getUpdatedAt())
                .items(itemResponses)
                .receipts(receiptResponses)
                .build();
    }

    private String getUserNameSafely(UUID userId) {
        if (userId == null) return null;
        try {
            UserSummaryDto user = iamApi.getUserById(userId);
            return user != null ? user.fullName() : null;
        } catch (Exception ex) {
            log.debug("User {} not found in IAM", userId);
            return null;
        }
    }

    private static final List<PurchaseOrderStatus> OPEN_STATUSES = List.of(
            PurchaseOrderStatus.CONFIRMED,
            PurchaseOrderStatus.PARTIALLY_RECEIVED
    );

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getIncomingStockQty(UUID variantId) {
        if (variantId == null) return BigDecimal.ZERO;
        List<PurchaseOrderItem> openItems = purchaseOrderItemRepository.findOpenItemsByVariantId(variantId, OPEN_STATUSES);
        return openItems.stream()
                .map(PurchaseOrderItem::getRemainingQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> getIncomingStockQtyMap(Collection<UUID> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) return Collections.emptyMap();
        List<PurchaseOrderItem> openItems = purchaseOrderItemRepository.findOpenItemsByVariantIds(variantIds, OPEN_STATUSES);

        Map<UUID, BigDecimal> result = new HashMap<>();
        for (UUID vId : variantIds) {
            result.put(vId, BigDecimal.ZERO);
        }
        for (PurchaseOrderItem item : openItems) {
            result.merge(item.getVariantId(), item.getRemainingQty(), BigDecimal::add);
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReceivablePurchaseOrderView> getReceivablePurchaseOrder(UUID purchaseOrderId) {
        if (purchaseOrderId == null) return Optional.empty();

        return purchaseOrderRepository.findById(purchaseOrderId).map(this::toReceivableView);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ReceivablePurchaseOrderView> lockReceivablePurchaseOrder(UUID purchaseOrderId) {
        if (purchaseOrderId == null) return Optional.empty();
        return purchaseOrderRepository.findByIdForUpdate(purchaseOrderId).map(this::toReceivableView);
    }

    private ReceivablePurchaseOrderView toReceivableView(PurchaseOrder po) {
        boolean receivable = OPEN_STATUSES.contains(po.getStatus());

        List<ReceivableItemView> items = po.getItems().stream()
                .map(item -> new ReceivableItemView(
                        item.getPurchaseOrderItemId(),
                        item.getVariantId(),
                        item.getSku(),
                        item.getProductName(),
                        item.getUnit(),
                        item.getUnitCost(),
                        item.getQuantityOrdered(),
                        item.getQuantityReceived() != null ? item.getQuantityReceived() : BigDecimal.ZERO,
                        item.getRemainingQty()
                ))
                .toList();

        return new ReceivablePurchaseOrderView(
                po.getPurchaseOrderId(),
                po.getPoCode(),
                po.getStatus().name(),
                receivable,
                po.getWarehouseCode(),
                po.getSupplierId(),
                items
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String applyGoodsReceipt(UUID purchaseOrderId, Map<UUID, BigDecimal> receivedByPurchaseOrderItemId) {
        if (receivedByPurchaseOrderItemId == null || receivedByPurchaseOrderItemId.isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_RECEIPT_ITEM_NOT_IN_PO, "(empty)");
        }

        // Tái nhập khóa: bên gọi đã giữ FOR UPDATE trong cùng transaction nên lời gọi này không chờ.
        PurchaseOrder po = purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));

        // Không bỏ qua im lặng: PO đã hủy/đóng/đổi trạng thái thì từ chối để cuộn ngược cả phiếu và tồn.
        if (!OPEN_STATUSES.contains(po.getStatus())) {
            throw new AppException(PurchasingErrorCode.PO_NOT_RECEIVABLE, po.getStatus().name());
        }

        Map<UUID, PurchaseOrderItem> itemById = new HashMap<>();
        for (PurchaseOrderItem item : po.getItems()) {
            itemById.put(item.getPurchaseOrderItemId(), item);
        }

        for (Map.Entry<UUID, BigDecimal> entry : receivedByPurchaseOrderItemId.entrySet()) {
            PurchaseOrderItem item = itemById.get(entry.getKey());
            BigDecimal qtyReceivedNow = entry.getValue();
            if (item == null || qtyReceivedNow == null || qtyReceivedNow.compareTo(BigDecimal.ZERO) <= 0) {
                throw new AppException(PurchasingErrorCode.PO_RECEIPT_ITEM_NOT_IN_PO, entry.getKey());
            }

            BigDecimal currentReceived = item.getQuantityReceived() != null ? item.getQuantityReceived() : BigDecimal.ZERO;
            BigDecimal newReceived = currentReceived.add(qtyReceivedNow);
            if (newReceived.compareTo(item.getQuantityOrdered()) > 0) {
                throw new AppException(PurchasingErrorCode.PO_RECEIPT_EXCEEDS_REMAINING, item.getSku());
            }
            item.setQuantityReceived(newReceived);
        }

        boolean allCompleted = po.getItems().stream()
                .allMatch(item -> item.getQuantityReceived() != null
                        && item.getQuantityReceived().compareTo(item.getQuantityOrdered()) >= 0);

        if (allCompleted) {
            po.setStatus(PurchaseOrderStatus.COMPLETED);
        } else {
            po.setStatus(PurchaseOrderStatus.PARTIALLY_RECEIVED);
        }

        purchaseOrderRepository.save(po);
        log.info("Updated PO {} status to {}", po.getPoCode(), po.getStatus());
        return po.getStatus().name();
    }
}
