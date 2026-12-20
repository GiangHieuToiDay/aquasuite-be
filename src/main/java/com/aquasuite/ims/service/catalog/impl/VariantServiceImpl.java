package com.aquasuite.ims.service.catalog.impl;

import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.entity.catalog.WarrantyPolicy;
import com.aquasuite.ims.event.catalog.ProductVariantChangedEvent;
import com.aquasuite.ims.enums.catalog.ProductStatus;
import com.aquasuite.ims.enums.catalog.ProductType;
import com.aquasuite.ims.enums.catalog.VariantSortBy;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.dto.catalog.request.VariantDeleteRequest;
import com.aquasuite.ims.dto.catalog.request.VariantMatrixRequest;
import com.aquasuite.ims.dto.catalog.request.VariantStatusRequest;
import com.aquasuite.ims.dto.catalog.request.VariantUpsertRequest;
import com.aquasuite.ims.dto.catalog.response.VariantDeletionEligibilityResponse;
import com.aquasuite.ims.dto.catalog.response.VariantResponse;
import com.aquasuite.ims.dto.catalog.response.VariantStatsResponse;
import com.aquasuite.ims.repository.catalog.ProductRepository;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.repository.catalog.WarrantyPolicyRepository;
import com.aquasuite.ims.exception.catalog.CatalogVariantErrorCode;
import com.aquasuite.ims.exception.catalog.VariantDeleteBlockedException;
import com.aquasuite.ims.service.inventory.InventoryService;
import com.aquasuite.ims.dto.inventory.response.VariantInventoryUsage;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.dto.sales.response.VariantDocumentUsage;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class VariantServiceImpl {
    ProductRepository productRepository;
    ProductVariantRepository variantRepository;
    WarrantyPolicyRepository warrantyPolicyRepository;
    InventoryService inventoryApi;
    SalesQueryService salesVariantUsageApi;
    JdbcTemplate jdbcTemplate;
    IamQueryService iamApi;
    ApplicationEventPublisher eventPublisher;
    @Transactional(readOnly = true)
    public Page<VariantResponse> list(
            UUID productId,
            String keyword,
            VariantStatus status,
            boolean missingPrice,
            String sortBy,
            String sortDir,
            String warehouseCode,
            Pageable pageable) {
        requireProduct(productId);
        String searchKeyword = (keyword == null || keyword.trim().isEmpty())
                ? null
                : "%" + keyword.trim().toLowerCase() + "%";
        VariantSortBy requestedSort = parseSortBy(sortBy);
        Sort.Direction direction = parseSortDirection(sortDir);
        String requestedWarehouse = normalizeWarehouseCode(warehouseCode);
        boolean canViewCost = canViewCostAndProfit();
        if (!canViewCost && (requestedSort == VariantSortBy.PROFIT || requestedSort == VariantSortBy.COST_PRICE)) {
            throw new AppException(CommonErrorCode.ACCESS_DENIED);
        }
        Pageable sortedPageable = pageRequest(pageable, requestedSort, direction);

        Page<ProductVariant> result = requestedSort == VariantSortBy.PROFIT
                ? variantRepository.searchByProfit(productId, searchKeyword, status, missingPrice, direction.name(),
                        PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()))
                : variantRepository.search(productId, searchKeyword, status, missingPrice, sortedPageable);

        Map<UUID, StockSummaryDto> rawStocks = inventoryApi.getStockSummaries(
                result.getContent().stream().map(ProductVariant::getVariantId).toList(), requestedWarehouse);
        Map<UUID, StockSummaryDto> stocks = rawStocks != null ? rawStocks : Collections.emptyMap();

        Map<UUID, BigDecimal> receiptCosts = canViewCost
                ? inventoryApi.getLatestReceiptCosts(
                        result.getContent().stream().map(ProductVariant::getVariantId).toList())
                : Map.of();

        return result.map(variant -> response(variant, stocks.get(variant.getVariantId()), requestedWarehouse,
                canViewCost, receiptCosts.get(variant.getVariantId())));
    }
    @Transactional(readOnly = true)
    public VariantStatsResponse stats(UUID productId) {
        requireProduct(productId);
        return new VariantStatsResponse(
                variantRepository.countByProductIdAndStatusNot(productId, VariantStatus.DELETED),
                variantRepository.countByProductIdAndStatus(productId, VariantStatus.ACTIVE),
                variantRepository.countByProductIdAndStatus(productId, VariantStatus.INACTIVE),
                variantRepository.countByProductIdAndStatusNotAndSellingPriceIsNull(productId, VariantStatus.DELETED));
    }
    @Transactional
    public VariantResponse create(UUID productId, VariantUpsertRequest request) {
        Product product = requireProduct(productId);
        assertPhysicalVariantAllowed(product);
        ProductVariant variant = new ProductVariant();
        apply(product, request, variant);
        variant.setProductId(productId);
        ensureUniqueSku(request.sku(), null);
        persist(variant);
        inventoryApi.initializeMainWarehouseInventory(variant.getVariantId());
        publish(variant, "CREATED", Map.of(), null);
        return response(variant);
    }
    @Transactional
    public List<VariantResponse> createMatrix(UUID productId, VariantMatrixRequest request) {
        Product product = requireProduct(productId);
        assertPhysicalVariantAllowed(product);
        Set<String> inputSkus = new HashSet<>();
        for (VariantUpsertRequest item : request.variants()) {
            String sku = normalizeSku(item.sku());
            if (!inputSkus.add(sku.toUpperCase(Locale.ROOT)) || variantRepository.existsBySkuIgnoreCase(sku)) {
                throw new AppException(CatalogVariantErrorCode.DUPLICATE_SKU);
            }
        }
        List<ProductVariant> saved = new ArrayList<>();
        for (VariantUpsertRequest item : request.variants()) {
            ProductVariant variant = new ProductVariant();
            apply(product, item, variant);
            variant.setProductId(productId);
            persist(variant);
            inventoryApi.initializeMainWarehouseInventory(variant.getVariantId());
            publish(variant, "CREATED", Map.of(), null);
            saved.add(variant);
        }
        return saved.stream().map(this::response).toList();
    }
    @Transactional
    public VariantResponse update(UUID productId, UUID variantId, VariantUpsertRequest request) {
        ProductVariant variant = requireVariant(productId, variantId);
        Product product = requireProduct(productId);
        assertPhysicalVariantAllowed(product);
        ensureUniqueSku(request.sku(), variantId);
        Map<String, Object> oldData = snapshot(variant);
        apply(product, request, variant);
        persist(variant);
        publish(variant, "UPDATED", oldData, null);
        return response(variant);
    }
    @Transactional
    public VariantResponse changeStatus(UUID productId, UUID variantId, VariantStatusRequest request) {
        ProductVariant variant = requireVariant(productId, variantId);
        if (request.status() == VariantStatus.DELETED)
            throw new AppException(CatalogVariantErrorCode.INVALID_STATUS);
        if (request.status() == VariantStatus.ACTIVE && variant.getSellingPrice() == null)
            throw new AppException(CatalogVariantErrorCode.RETAIL_PRICE_REQUIRED);
        Map<String, Object> oldData = snapshot(variant);
        variant.setStatus(request.status());
        ProductVariant saved = variantRepository.save(variant);
        publish(saved, "STATUS_CHANGED", oldData, null);
        return response(saved);
    }
    @Transactional(readOnly = true)
    public VariantDeletionEligibilityResponse deletionEligibility(UUID productId, UUID variantId) {
        requireVariant(productId, variantId);
        return usage(variantId);
    }
    @Transactional
    public void delete(UUID productId, UUID variantId, VariantDeleteRequest request) {
        if (!request.confirmed())
            throw new AppException(CatalogVariantErrorCode.INVALID_DELETE_CONFIRMATION);
        ProductVariant variant = requireVariantForUpdate(productId, variantId);
        Map<String, Object> deletedSnapshot = snapshot(variant);
        VariantDeletionEligibilityResponse usage = usage(variantId, true);
        if (!usage.eligible())
            throw new VariantDeleteBlockedException(usage);
        deletedSnapshot.put("deletionEligibility", deletionEligibilitySnapshot(usage));
        salesVariantUsageApi.removeVariantFromCarts(variantId);
        jdbcTemplate.update("DELETE FROM public.product_images WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM public.bundle_items WHERE variant_id = ?", variantId);
        removeInactiveBundleComponentReferences(variantId);
        inventoryApi.deleteEmptyVariantInventory(variantId);
        variantRepository.delete(variant);
        variantRepository.flush();
        eventPublisher.publishEvent(new ProductVariantChangedEvent(iamApi.getCurrentUserId(), variantId, "DELETED",
                deletedSnapshot, Map.of(), request.reason()));
    }

    private VariantDeletionEligibilityResponse usage(UUID variantId) {
        return usage(variantId, false);
    }

    private VariantDeletionEligibilityResponse usage(UUID variantId, boolean lockInventory) {
        VariantInventoryUsage inventory = lockInventory
                ? inventoryApi.lockAndGetVariantDeletionUsage(variantId)
                : inventoryApi.getVariantDeletionUsage(variantId);
        VariantDocumentUsage documents = salesVariantUsageApi.getVariantDocumentUsage(variantId);
        long bundleCount = countActiveBundleItems(variantId);
        long bundleOptionCount = countActiveBundleOptions(variantId);
        boolean eligible = inventory.canDelete() && !documents.hasBlockingDocument()
                && bundleCount == 0 && bundleOptionCount == 0;
        return new VariantDeletionEligibilityResponse(variantId, inventory.onHandQty(), inventory.reservedQty(),
                documents.goodsReceiptCount(), inventory.stockMovementCount(), documents.dispatchCount(),
                documents.quotationCount(),
                documents.orderCount(), documents.invoiceCount(), inventory.stockCountItemCount(), bundleCount,
                bundleOptionCount, documents.purchaseOrderCount(), documents.deliveryItemCount(),
                documents.cartItemCount(), eligible);
    }

    private long countActiveBundleItems(UUID variantId) {
        return count("SELECT COUNT(*) FROM public.bundle_items item JOIN public.products product "
                + "ON product.product_id = item.bundle_product_id WHERE item.variant_id = ? AND product.status = 'ACTIVE'",
                variantId);
    }

    private long countActiveBundleOptions(UUID variantId) {
        return count("SELECT COUNT(*) FROM public.bundle_component_groups component "
                + "JOIN public.products product ON product.product_id = component.bundle_product_id "
                + "WHERE product.status = 'ACTIVE' AND (component.default_variant_id = ? OR ? = ANY(component.allowed_variant_ids))",
                variantId, variantId);
    }

    private long count(String sql, Object... parameters) {
        Long result = jdbcTemplate.queryForObject(sql, Long.class, parameters);
        return result == null ? 0 : result;
    }

    private void removeInactiveBundleComponentReferences(UUID variantId) {
        jdbcTemplate.update("DELETE FROM public.bundle_component_groups component USING public.products product "
                + "WHERE component.bundle_product_id = product.product_id AND product.status <> 'ACTIVE' "
                + "AND component.default_variant_id = ?", variantId);
        jdbcTemplate.update(
                "UPDATE public.bundle_component_groups component SET allowed_variant_ids = array_remove(component.allowed_variant_ids, ?) "
                        + "FROM public.products product WHERE component.bundle_product_id = product.product_id "
                        + "AND product.status <> 'ACTIVE' AND component.default_variant_id <> ? "
                        + "AND ? = ANY(component.allowed_variant_ids)",
                variantId, variantId, variantId);
    }

    private void apply(Product product, VariantUpsertRequest request, ProductVariant target) {
        BigDecimal cost = request.costPrice();
        BigDecimal retail = request.sellingPrice();
        if (request.status() == VariantStatus.DELETED) {
            throw new AppException(CatalogVariantErrorCode.INVALID_STATUS);
        }
        if (cost != null && retail != null && retail.compareTo(cost) < 0 && !request.acknowledgeBelowCost()) {
            throw new AppException(CatalogVariantErrorCode.PRICE_WARNING_ACK_REQUIRED);
        }
        target.setSku(normalizeSku(request.sku()));
        target.setVariantName(request.variantName().trim());
        target.setUnit(request.unit().trim());
        target.setConversionRate(request.conversionRate());
        target.setColor(blankToNull(request.color()));
        target.setSize(blankToNull(request.size()));
        target.setWeight(request.weight());
        target.setTechnicalSpec(
                mergeSpecifications(product.getSpecifications(), target.getTechnicalSpec(), request.technicalSpec()));
        target.setCostPrice(cost == null ? BigDecimal.ZERO : cost);
        target.setSellingPrice(retail);
        target.setWarrantyPolicyId(resolveWarrantyPolicyId(product, request.warrantyPolicyId()));
        target.setSerialTracking(Boolean.TRUE.equals(request.serialTracking()));
        target.setStatus(retail == null ? VariantStatus.INACTIVE
                : request.status() == null ? VariantStatus.ACTIVE : request.status());
    }

    private void ensureUniqueSku(String sku, UUID currentId) {
        variantRepository.findBySkuIgnoreCase(normalizeSku(sku))
                .filter(existing -> !existing.getVariantId().equals(currentId))
                .ifPresent(existing -> {
                    throw new AppException(CatalogVariantErrorCode.DUPLICATE_SKU);
                });
    }

    private void persist(ProductVariant variant) {
        try {
            variantRepository.saveAndFlush(variant);
        } catch (DataIntegrityViolationException exception) {
            throw new AppException(CatalogVariantErrorCode.DUPLICATE_SKU);
        }
    }

    private Product requireProduct(UUID productId) {
        return productRepository.findById(productId).filter(product -> product.getStatus() != ProductStatus.DELETED)
                .orElseThrow(() -> new AppException(CatalogVariantErrorCode.PRODUCT_NOT_FOUND));
    }

    private ProductVariant requireVariant(UUID productId, UUID variantId) {
        requireProduct(productId);
        return variantRepository.findById(variantId)
                .filter(variant -> variant.getProductId().equals(productId)
                        && variant.getStatus() != VariantStatus.DELETED)
                .orElseThrow(() -> new AppException(CatalogVariantErrorCode.VARIANT_NOT_FOUND));
    }

    private ProductVariant requireVariantForUpdate(UUID productId, UUID variantId) {
        requireProduct(productId);
        return variantRepository.findByProductIdAndVariantIdForUpdate(productId, variantId)
                .filter(variant -> variant.getStatus() != VariantStatus.DELETED)
                .orElseThrow(() -> new AppException(CatalogVariantErrorCode.VARIANT_NOT_FOUND));
    }

    private boolean canViewCostAndProfit() {
        UserSummaryDto currentUser = iamApi.getCurrentUser();
        if (currentUser == null || currentUser.roles() == null) {
            return false;
        }
        return currentUser.roles().stream()
                .filter(Objects::nonNull)
                .map(role -> role.trim().toUpperCase(Locale.ROOT))
                .anyMatch(role -> role.equals("SHOP_OWNER")
                        || role.equals("ROLE_SHOP_OWNER")
                        || role.equals("ACCOUNTANT")
                        || role.equals("ROLE_ACCOUNTANT"));
    }

    private VariantResponse response(ProductVariant value) {
        Optional<StockSummaryDto> stock = inventoryApi.getStockSummary(value.getVariantId());
        return response(value, stock == null ? null : stock.orElse(null), null, true,
                inventoryApi.getLatestReceiptCosts(List.of(value.getVariantId())).get(value.getVariantId()));
    }

    private VariantResponse response(ProductVariant value, StockSummaryDto stock, String requestedWarehouse,
            boolean includeCostPrice, BigDecimal lastReceiptCost) {
        boolean warehouseMatched = stock != null
                && (requestedWarehouse == null || requestedWarehouse.equalsIgnoreCase(stock.warehouseCode()));
        return new VariantResponse(
                value.getVariantId(), value.getProductId(), value.getSku(), value.getVariantName(), value.getUnit(),
                value.getConversionRate(),
                value.getColor(), value.getSize(), value.getWeight(), value.getTechnicalSpec(),
                includeCostPrice ? value.getCostPrice() : null,
                value.getSellingPrice(),
                value.getWarrantyPolicyId(), Boolean.TRUE.equals(value.getSerialTracking()), value.getStatus().name(),
                warehouseMatched ? stock.warehouseCode() : requestedWarehouse,
                warehouseMatched ? stock.onHandQty() : BigDecimal.ZERO,
                warehouseMatched ? stock.reservedQty() : BigDecimal.ZERO,
                warehouseMatched ? stock.availableQty() : BigDecimal.ZERO,
                warehouseMatched ? stock.minimumQty() : BigDecimal.ZERO,
                warehouseMatched && stock.isLowStock(),
                includeCostPrice ? lastReceiptCost : null);
    }

    private void assertPhysicalVariantAllowed(Product product) {
        if (product.getProductType() == ProductType.BUNDLE) {
            throw new AppException(CatalogVariantErrorCode.BUNDLE_VARIANT_NOT_ALLOWED);
        }
    }

    private Map<String, Object> mergeSpecifications(
            Map<String, Object> productSpecifications,
            Map<String, Object> existingVariantSpecifications,
            Map<String, Object> requestedVariantSpecifications) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (productSpecifications != null) {
            merged.putAll(productSpecifications);
        }
        if (existingVariantSpecifications != null) {
            merged.putAll(existingVariantSpecifications);
        }
        if (requestedVariantSpecifications != null) {
            requestedVariantSpecifications.forEach((key, value) -> {
                if (key != null && !key.isBlank() && value != null) {
                    merged.put(key.trim(), value);
                }
            });
        }
        return merged;
    }

    private UUID resolveWarrantyPolicyId(Product product, UUID requestedPolicyId) {
        if (requestedPolicyId == null) {
            if (product.getBrandId() == null) {
                return null;
            }
            return warrantyPolicyRepository
                    .findFirstByBrandIdAndCategoryIdAndStatus(product.getBrandId(), product.getCategoryId(), "ACTIVE")
                    .map(WarrantyPolicy::getWarrantyPolicyId)
                    .orElse(null);
        }

        WarrantyPolicy policy = warrantyPolicyRepository.findById(requestedPolicyId)
                .orElseThrow(() -> new AppException(CatalogVariantErrorCode.WARRANTY_POLICY_NOT_APPLICABLE));
        if (!"ACTIVE".equals(policy.getStatus())
                || product.getBrandId() == null
                || !product.getBrandId().equals(policy.getBrandId())
                || !product.getCategoryId().equals(policy.getCategoryId())) {
            throw new AppException(CatalogVariantErrorCode.WARRANTY_POLICY_NOT_APPLICABLE);
        }
        return policy.getWarrantyPolicyId();
    }

    private VariantSortBy parseSortBy(String value) {
        if (value == null || value.isBlank() || "default".equalsIgnoreCase(value)) {
            return VariantSortBy.DEFAULT;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "sku" -> VariantSortBy.SKU;
            case "attributes", "attribute" -> VariantSortBy.ATTRIBUTES;
            case "unit" -> VariantSortBy.UNIT;
            case "costprice", "cost_price" -> VariantSortBy.COST_PRICE;
            case "sellingprice", "selling_price", "price" -> VariantSortBy.SELLING_PRICE;
            case "profit" -> VariantSortBy.PROFIT;
            case "status" -> VariantSortBy.STATUS;
            default -> throw new AppException(CatalogVariantErrorCode.INVALID_SORT_FIELD);
        };
    }

    private Sort.Direction parseSortDirection(String value) {
        if (value == null || value.isBlank()) {
            return Sort.Direction.DESC;
        }
        try {
            return Sort.Direction.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new AppException(CatalogVariantErrorCode.INVALID_SORT_DIRECTION);
        }
    }

    private Pageable pageRequest(Pageable pageable, VariantSortBy sortBy, Sort.Direction direction) {
        List<String> properties = switch (sortBy) {
            case SKU -> List.of("sku");
            case ATTRIBUTES -> List.of("color", "size");
            case UNIT -> List.of("unit");
            case COST_PRICE -> List.of("costPrice");
            case SELLING_PRICE -> List.of("sellingPrice");
            case STATUS -> List.of("status");
            default -> List.of("createdAt");
        };
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), direction,
                properties.toArray(String[]::new));
    }

    private String normalizeWarehouseCode(String warehouseCode) {
        if (warehouseCode == null || warehouseCode.isBlank()) {
            throw new AppException(CatalogVariantErrorCode.INVALID_WAREHOUSE_CODE);
        }
        return warehouseCode.trim();
    }

    private Map<String, Object> snapshot(ProductVariant value) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sku", value.getSku());
        data.put("variantName", value.getVariantName());
        data.put("status", value.getStatus().name());
        data.put("costPrice", value.getCostPrice());
        data.put("sellingPrice", value.getSellingPrice());
        data.put("productId", value.getProductId());
        return data;
    }

    private Map<String, Object> deletionEligibilitySnapshot(VariantDeletionEligibilityResponse usage) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("onHandQty", usage.onHandQty());
        data.put("reservedQty", usage.reservedQty());
        data.put("goodsReceiptCount", usage.goodsReceiptCount());
        data.put("stockMovementCount", usage.stockMovementCount());
        data.put("dispatchCount", usage.dispatchCount());
        data.put("quotationCount", usage.quotationCount());
        data.put("orderCount", usage.orderCount());
        data.put("invoiceCount", usage.invoiceCount());
        data.put("stockCountItemCount", usage.stockCountItemCount());
        data.put("activeBundleCount", usage.activeBundleCount());
        data.put("activeBundleOptionCount", usage.activeBundleOptionCount());
        data.put("purchaseOrderCount", usage.purchaseOrderCount());
        data.put("deliveryItemCount", usage.deliveryItemCount());
        data.put("cartItemCount", usage.cartItemCount());
        return data;
    }

    private void publish(ProductVariant value, String action, Map<String, Object> oldData, String reason) {
        eventPublisher.publishEvent(new ProductVariantChangedEvent(iamApi.getCurrentUserId(), value.getVariantId(),
                action, oldData, snapshot(value), reason));
    }

    private String normalizeSku(String value) {
        return value == null ? "" : value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
