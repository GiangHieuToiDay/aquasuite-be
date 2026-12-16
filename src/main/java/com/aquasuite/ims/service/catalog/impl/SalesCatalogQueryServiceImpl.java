package com.aquasuite.ims.service.catalog.impl;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.request.BundlePageRequest;
import com.aquasuite.ims.dto.catalog.response.BundleResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogDetailResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogItemResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogPageResponse;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.entity.catalog.Brand;
import com.aquasuite.ims.entity.catalog.BundleConfiguration;
import com.aquasuite.ims.entity.catalog.Category;
import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.entity.catalog.ProductImage;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.enums.catalog.ProductStatus;
import com.aquasuite.ims.enums.catalog.ProductType;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.repository.catalog.BrandRepository;
import com.aquasuite.ims.repository.catalog.CategoryRepository;
import com.aquasuite.ims.repository.catalog.ProductImageRepository;
import com.aquasuite.ims.repository.catalog.ProductRepository;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.service.catalog.BundleService;
import com.aquasuite.ims.service.catalog.SalesCatalogQueryService;
import com.aquasuite.ims.service.inventory.InventoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Collator;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SalesCatalogQueryServiceImpl implements SalesCatalogQueryService {

    private static final BigDecimal DEFAULT_FALLBACK_STOCK = BigDecimal.valueOf(50);
    private static final BigDecimal PRICE_1M = new BigDecimal("1000000");
    private static final BigDecimal PRICE_10M = new BigDecimal("10000000");
    private static final int DEFAULT_PAGE_SIZE = 12;
    private static final int MAX_PAGE_SIZE = 100;

    private final ProductVariantRepository variantRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final ProductImageRepository imageRepository;
    private final InventoryService inventoryApi;
    private final BundleService bundleService;

    private record CatalogEntry(
            UUID variantId,
            UUID productId,
            String sku,
            String name,
            String brand,
            String category,
            String unit,
            BigDecimal sellingPrice,
            BigDecimal availableStock,
            boolean isCombo,
            String description,
            Map<String, Object> specifications,
            List<String> components,
            List<UUID> fallbackImageVariantIds,
            List<UUID> componentVariantIds,
            boolean hasImage
    ) {}

    @Override
    public SalesCatalogPageResponse getPagedCatalog(
            String tab,
            String keyword,
            String brand,
            String category,
            String priceRange,
            boolean inStockOnly,
            String sortBy,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String normalizedTab = tab != null ? tab.trim().toUpperCase(Locale.ROOT) : "ALL";

        CatalogSnapshot snapshot = buildSnapshot();

        List<CatalogEntry> regularEntries = snapshot.regularEntries();
        List<CatalogEntry> comboEntries = snapshot.comboEntries();

        // Category & brand metadata computed on the full tab scope (or regular items for storefront facets)
        List<CatalogEntry> facetScope = switch (normalizedTab) {
            case "PRODUCT" -> regularEntries;
            case "COMBO" -> comboEntries;
            default -> snapshot.allEntries();
        };

        Map<String, Long> categoryCounts = new LinkedHashMap<>();
        Set<String> brandSet = new LinkedHashSet<>();
        for (CatalogEntry entry : facetScope) {
            if (entry.category() != null && !entry.category().isBlank()) {
                categoryCounts.merge(entry.category(), 1L, Long::sum);
            }
            if (entry.brand() != null && !entry.brand().isBlank()) {
                brandSet.add(entry.brand().trim());
            }
        }
        List<SalesCatalogPageResponse.CategoryCount> categoryOptions = categoryCounts.entrySet().stream()
                .map(e -> SalesCatalogPageResponse.CategoryCount.builder()
                        .name(e.getKey())
                        .count(e.getValue())
                        .build())
                .toList();
        List<String> brandOptions = brandSet.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();

        String normalizedQuery = normalizeText(keyword);
        String normalizedBrandFilter = normalizeFilterValue(brand);
        String normalizedCategoryFilter = normalizeFilterValue(category);

        List<CatalogEntry> filtered = facetScope.stream()
                .filter(entry -> matchesBrand(entry, normalizedBrandFilter))
                .filter(entry -> matchesCategory(entry, normalizedCategoryFilter))
                .filter(entry -> !inStockOnly || (entry.availableStock() != null && entry.availableStock().compareTo(BigDecimal.ZERO) > 0))
                .filter(entry -> matchesPriceRange(entry.sellingPrice(), priceRange))
                .filter(entry -> matchesKeyword(entry, normalizedQuery))
                .collect(Collectors.toCollection(ArrayList::new));

        sortEntries(filtered, sortBy);

        long totalElements = filtered.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        int fromIndex = Math.min(safePage * safeSize, filtered.size());
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        List<CatalogEntry> pagedEntries = filtered.subList(fromIndex, toIndex);

        List<CatalogEntry> featuredEntries = Collections.emptyList();
        if (safePage == 0 && ("PRODUCT".equals(normalizedTab) || "ALL".equals(normalizedTab))) {
            List<CatalogEntry> inStockRegular = regularEntries.stream()
                    .filter(e -> e.availableStock() != null && e.availableStock().compareTo(BigDecimal.ZERO) > 0)
                    .toList();
            List<CatalogEntry> spotlightPool = (inStockRegular.isEmpty() ? regularEntries : inStockRegular).stream()
                    .sorted(Comparator.comparingInt((CatalogEntry e) -> e.hasImage() ? 0 : 1))
                    .toList();
            featuredEntries = spotlightPool.subList(0, Math.min(4, spotlightPool.size()));
        }

        List<CatalogEntry> entriesNeedingImages = new ArrayList<>(pagedEntries.size() + featuredEntries.size());
        entriesNeedingImages.addAll(pagedEntries);
        entriesNeedingImages.addAll(featuredEntries);
        Map<UUID, String> imageMap = resolveImagesForEntries(entriesNeedingImages);

        List<SalesCatalogItemResponse> items = pagedEntries.stream()
                .map(entry -> toResponse(entry, imageMap))
                .toList();
        List<SalesCatalogItemResponse> featuredItems = featuredEntries.stream()
                .map(entry -> toResponse(entry, imageMap))
                .toList();

        return SalesCatalogPageResponse.builder()
                .items(items)
                .page(safePage)
                .size(safeSize)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .totalRegularCount(regularEntries.size())
                .totalComboCount(comboEntries.size())
                .categories(categoryOptions)
                .brands(brandOptions)
                .featuredItems(featuredItems)
                .build();
    }

    @Override
    public SalesCatalogDetailResponse getCatalogItemDetail(String idOrSku) {
        if (idOrSku == null || idOrSku.isBlank()) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Thiếu mã hoặc ID sản phẩm");
        }
        String trimmed = idOrSku.trim();
        UUID parsedId = tryParseUuid(trimmed);

        CatalogSnapshot snapshot = buildSnapshot();
        CatalogEntry target = snapshot.allEntries().stream()
                .filter(e -> (parsedId != null && parsedId.equals(e.variantId()))
                        || (e.sku() != null && e.sku().equalsIgnoreCase(trimmed)))
                .findFirst()
                .orElseThrow(() -> new AppException(CommonErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy sản phẩm: " + trimmed));

        Map<UUID, CatalogEntry> entryById = snapshot.allEntries().stream()
                .collect(Collectors.toMap(CatalogEntry::variantId, e -> e, (a, b) -> a));

        List<CatalogEntry> componentEntries = new ArrayList<>();
        if (target.isCombo() && target.componentVariantIds() != null) {
            for (UUID compVariantId : target.componentVariantIds()) {
                CatalogEntry comp = entryById.get(compVariantId);
                if (comp != null) {
                    componentEntries.add(comp);
                }
            }
        }

        List<CatalogEntry> relatedEntries = new ArrayList<>(4);
        List<CatalogEntry> others = snapshot.regularEntries().stream()
                .filter(e -> !e.variantId().equals(target.variantId()))
                .toList();
        for (CatalogEntry candidate : others) {
            if (Objects.equals(candidate.category(), target.category())) {
                relatedEntries.add(candidate);
                if (relatedEntries.size() >= 4) break;
            }
        }
        if (relatedEntries.size() < 4) {
            for (CatalogEntry candidate : others) {
                if (!Objects.equals(candidate.category(), target.category())
                        && Objects.equals(candidate.brand(), target.brand())) {
                    relatedEntries.add(candidate);
                    if (relatedEntries.size() >= 4) break;
                }
            }
        }
        if (relatedEntries.size() < 4) {
            Set<UUID> picked = relatedEntries.stream().map(CatalogEntry::variantId).collect(Collectors.toSet());
            for (CatalogEntry candidate : others) {
                if (!picked.contains(candidate.variantId())) {
                    relatedEntries.add(candidate);
                    if (relatedEntries.size() >= 4) break;
                }
            }
        }

        List<CatalogEntry> allNeeded = new ArrayList<>();
        allNeeded.add(target);
        allNeeded.addAll(componentEntries);
        allNeeded.addAll(relatedEntries);
        Map<UUID, String> imageMap = resolveImagesForEntries(allNeeded);

        return SalesCatalogDetailResponse.builder()
                .item(toResponse(target, imageMap))
                .componentItems(componentEntries.stream().map(e -> toResponse(e, imageMap)).toList())
                .relatedItems(relatedEntries.stream().map(e -> toResponse(e, imageMap)).toList())
                .build();
    }

    private record CatalogSnapshot(
            List<CatalogEntry> regularEntries,
            List<CatalogEntry> comboEntries,
            List<CatalogEntry> allEntries
    ) {}

    private CatalogSnapshot buildSnapshot() {
        List<ProductVariant> variants = variantRepository.findByStatus(VariantStatus.ACTIVE);

        Set<UUID> productIds = variants.stream()
                .map(ProductVariant::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Product> productMap = productIds.isEmpty()
                ? Collections.emptyMap()
                : productRepository.findAllById(productIds).stream()
                        .collect(Collectors.toMap(Product::getProductId, p -> p, (a, b) -> a));

        Map<UUID, String> categoryNameMap = new HashMap<>();
        for (Category cat : categoryRepository.findAll()) {
            if (cat.getCategoryId() != null && cat.getCategoryName() != null) {
                categoryNameMap.putIfAbsent(cat.getCategoryId(), cat.getCategoryName());
            }
        }
        Map<UUID, String> brandNameMap = new HashMap<>();
        for (Brand br : brandRepository.findAll()) {
            if (br.getBrandId() != null && br.getBrandName() != null) {
                brandNameMap.putIfAbsent(br.getBrandId(), br.getBrandName());
            }
        }

        // Load published active bundles
        List<BundleResponse> publishedBundles = new ArrayList<>();
        try {
            int bundlePageIdx = 0;
            Instant now = Instant.now();
            PageResponse<BundleResponse> bundlePage;
            do {
                bundlePage = bundleService.getBundleList(
                        new BundlePageRequest(bundlePageIdx++, 100, null, ProductStatus.ACTIVE, BundleConfiguration.PublicationStatus.PUBLISHED));
                if (bundlePage == null || bundlePage.getItems() == null) {
                    break;
                }
                for (BundleResponse b : bundlePage.getItems()) {
                    if (b == null) continue;
                    if (b.validFrom() != null && b.validFrom().isAfter(now)) continue;
                    if (b.validUntil() != null && !b.validUntil().isAfter(now)) continue;
                    publishedBundles.add(b);
                }
            } while (bundlePageIdx < bundlePage.getTotalPages());
        } catch (Exception ex) {
            log.warn("Could not load published bundles into sales catalog: {}", ex.getMessage());
        }

        Set<UUID> allVariantIds = variants.stream()
                .map(ProductVariant::getVariantId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        for (BundleResponse b : publishedBundles) {
            if (b.items() != null) {
                for (BundleResponse.Item it : b.items()) {
                    if (it.variantId() != null) {
                        allVariantIds.add(it.variantId());
                    }
                }
            }
        }
        Map<UUID, StockSummaryDto> stockMap = allVariantIds.isEmpty()
                ? Collections.emptyMap()
                : inventoryApi.getStockSummaries(allVariantIds);

        Set<UUID> rawVariantImgs = imageRepository.findDistinctVariantIdsWithImage();
        Set<UUID> variantIdsWithImage = rawVariantImgs != null ? rawVariantImgs : Collections.emptySet();
        Set<UUID> rawProductImgs = imageRepository.findDistinctProductIdsWithImage();
        Set<UUID> productIdsWithImage = rawProductImgs != null ? rawProductImgs : Collections.emptySet();

        List<CatalogEntry> regularEntries = new ArrayList<>();
        for (ProductVariant v : variants) {
            Product p = v.getProductId() != null ? productMap.get(v.getProductId()) : null;
            if (p != null && p.getProductType() == ProductType.BUNDLE) {
                continue;
            }
            String category = (p != null && p.getCategoryId() != null)
                    ? categoryNameMap.getOrDefault(p.getCategoryId(), "Thiết bị")
                    : "Thiết bị";
            String brand = (p != null && p.getBrandId() != null)
                    ? brandNameMap.getOrDefault(p.getBrandId(), "TOTO")
                    : "TOTO";
            BigDecimal stock = stockMap.containsKey(v.getVariantId())
                    ? stockMap.get(v.getVariantId()).availableQty()
                    : DEFAULT_FALLBACK_STOCK;
            boolean hasImage = (v.getVariantId() != null && variantIdsWithImage.contains(v.getVariantId()))
                    || (v.getProductId() != null && productIdsWithImage.contains(v.getProductId()));

            regularEntries.add(new CatalogEntry(
                    v.getVariantId(),
                    v.getProductId(),
                    v.getSku(),
                    v.getVariantName(),
                    brand,
                    category,
                    v.getUnit(),
                    v.getSellingPrice() != null ? v.getSellingPrice() : BigDecimal.ZERO,
                    stock != null ? stock : BigDecimal.ZERO,
                    false,
                    p != null ? p.getDescription() : "",
                    p != null ? p.getSpecifications() : null,
                    null,
                    Collections.emptyList(),
                    Collections.emptyList(),
                    hasImage
            ));
        }

        List<CatalogEntry> comboEntries = new ArrayList<>();
        for (BundleResponse b : publishedBundles) {
            String bundleBrand = b.brandId() != null
                    ? brandNameMap.getOrDefault(b.brandId(), "AQUA-COMBO")
                    : "AQUA-COMBO";
            BigDecimal minComboStock = BigDecimal.ZERO;
            List<String> components = new ArrayList<>();
            List<UUID> fallbackImgVariantIds = new ArrayList<>();
            List<UUID> compVariantIds = new ArrayList<>();
            if (b.items() != null && !b.items().isEmpty()) {
                BigDecimal minStock = null;
                for (BundleResponse.Item it : b.items()) {
                    components.add(it.name() + " (" + it.sku() + ") x" + it.quantity());
                    if (it.variantId() != null) {
                        fallbackImgVariantIds.add(it.variantId());
                        compVariantIds.add(it.variantId());
                    }
                    StockSummaryDto compStock = stockMap.get(it.variantId());
                    BigDecimal available = (compStock != null && compStock.availableQty() != null)
                            ? compStock.availableQty()
                            : DEFAULT_FALLBACK_STOCK;
                    BigDecimal maxCombos = available.divide(
                            BigDecimal.valueOf(Math.max(1, it.quantity())), 0, RoundingMode.FLOOR);
                    if (minStock == null || maxCombos.compareTo(minStock) < 0) {
                        minStock = maxCombos;
                    }
                }
                if (minStock != null) {
                    minComboStock = minStock.max(BigDecimal.ZERO);
                }
            }
            boolean hasComboImage = (b.bundleId() != null
                    && (variantIdsWithImage.contains(b.bundleId()) || productIdsWithImage.contains(b.bundleId())))
                    || fallbackImgVariantIds.stream().anyMatch(variantIdsWithImage::contains);

            comboEntries.add(new CatalogEntry(
                    b.bundleId(),
                    b.bundleId(),
                    b.productCode(),
                    b.name(),
                    bundleBrand,
                    "Combo Dự Án",
                    "Gói",
                    b.packagePrice() != null ? b.packagePrice() : BigDecimal.ZERO,
                    minComboStock,
                    true,
                    b.description(),
                    null,
                    components,
                    fallbackImgVariantIds,
                    compVariantIds,
                    hasComboImage
            ));
        }

        List<CatalogEntry> allEntries = new ArrayList<>(regularEntries.size() + comboEntries.size());
        allEntries.addAll(regularEntries);
        allEntries.addAll(comboEntries);
        return new CatalogSnapshot(regularEntries, comboEntries, allEntries);
    }

    private Map<UUID, String> resolveImagesForEntries(Collection<CatalogEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<UUID> variantIds = new HashSet<>();
        Set<UUID> productIds = new HashSet<>();
        for (CatalogEntry entry : entries) {
            if (entry.variantId() != null) {
                variantIds.add(entry.variantId());
            }
            if (entry.productId() != null) {
                productIds.add(entry.productId());
            }
            if (entry.fallbackImageVariantIds() != null) {
                variantIds.addAll(entry.fallbackImageVariantIds());
            }
        }

        Map<UUID, String> imageMap = new HashMap<>();
        if (!variantIds.isEmpty()) {
            for (ProductImage img : imageRepository.findByVariantIdIn(variantIds)) {
                if (img.getVariantId() != null && img.getImageUrl() != null && !img.getImageUrl().isBlank()) {
                    if (Boolean.TRUE.equals(img.getIsPrimary()) || !imageMap.containsKey(img.getVariantId())) {
                        imageMap.put(img.getVariantId(), img.getImageUrl());
                    }
                }
            }
        }
        if (!productIds.isEmpty()) {
            for (ProductImage img : imageRepository.findByProductIdIn(productIds)) {
                if (img.getProductId() != null && img.getImageUrl() != null && !img.getImageUrl().isBlank()) {
                    if (Boolean.TRUE.equals(img.getIsPrimary()) || !imageMap.containsKey(img.getProductId())) {
                        imageMap.put(img.getProductId(), img.getImageUrl());
                    }
                }
            }
        }
        return imageMap;
    }

    private SalesCatalogItemResponse toResponse(CatalogEntry entry, Map<UUID, String> imageMap) {
        String imgUrl = imageMap.get(entry.variantId());
        if (imgUrl == null && entry.productId() != null) {
            imgUrl = imageMap.get(entry.productId());
        }
        if (imgUrl == null && entry.fallbackImageVariantIds() != null) {
            for (UUID fallbackVarId : entry.fallbackImageVariantIds()) {
                imgUrl = imageMap.get(fallbackVarId);
                if (imgUrl != null) break;
            }
        }
        return SalesCatalogItemResponse.builder()
                .variantId(entry.variantId())
                .sku(entry.sku())
                .name(entry.name())
                .brand(entry.brand())
                .category(entry.category())
                .unit(entry.unit())
                .sellingPrice(entry.sellingPrice())
                .availableStock(entry.availableStock())
                .isCombo(entry.isCombo())
                .description(entry.description())
                .imageUrl(imgUrl)
                .specifications(entry.specifications())
                .components(entry.components())
                .build();
    }

    private boolean matchesBrand(CatalogEntry entry, String normalizedBrand) {
        if (normalizedBrand == null) return true;
        String itemBrand = normalizeText(entry.brand());
        return itemBrand.equals(normalizedBrand)
                || itemBrand.contains(normalizedBrand)
                || normalizedBrand.contains(itemBrand);
    }

    private boolean matchesCategory(CatalogEntry entry, String normalizedCategory) {
        if (normalizedCategory == null) return true;
        return normalizeText(entry.category()).equals(normalizedCategory);
    }

    private boolean matchesPriceRange(BigDecimal price, String priceRange) {
        if (priceRange == null || priceRange.isBlank() || "ALL".equalsIgnoreCase(priceRange)) {
            return true;
        }
        BigDecimal safePrice = price != null ? price : BigDecimal.ZERO;
        return switch (priceRange.trim().toUpperCase(Locale.ROOT)) {
            case "UNDER_1M" -> safePrice.compareTo(PRICE_1M) < 0;
            case "FROM_1M_TO_10M" -> safePrice.compareTo(PRICE_1M) >= 0 && safePrice.compareTo(PRICE_10M) <= 0;
            case "OVER_10M" -> safePrice.compareTo(PRICE_10M) > 0;
            default -> true;
        };
    }

    private boolean matchesKeyword(CatalogEntry entry, String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return true;
        if (normalizeText(entry.name()).contains(normalizedQuery)) return true;
        if (normalizeText(entry.sku()).contains(normalizedQuery)) return true;
        if (normalizeText(entry.brand()).contains(normalizedQuery)) return true;
        if (normalizeText(entry.category()).contains(normalizedQuery)) return true;
        if (normalizeText(entry.description()).contains(normalizedQuery)) return true;
        if (entry.specifications() != null) {
            for (Object val : entry.specifications().values()) {
                if (val != null && normalizeText(String.valueOf(val)).contains(normalizedQuery)) {
                    return true;
                }
            }
        }
        if (entry.components() != null) {
            for (String comp : entry.components()) {
                if (normalizeText(comp).contains(normalizedQuery)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void sortEntries(List<CatalogEntry> entries, String sortBy) {
        Comparator<CatalogEntry> imageFirst = Comparator.comparingInt(e -> e.hasImage() ? 0 : 1);
        if (sortBy == null || sortBy.isBlank() || "RECOMMENDED".equalsIgnoreCase(sortBy)) {
            entries.sort(imageFirst);
            return;
        }
        Comparator<CatalogEntry> secondary = switch (sortBy.trim().toUpperCase(Locale.ROOT)) {
            case "PRICE_ASC" -> Comparator.comparing(
                    e -> e.sellingPrice() != null ? e.sellingPrice() : BigDecimal.ZERO);
            case "PRICE_DESC" -> Comparator.comparing(
                    (CatalogEntry e) -> e.sellingPrice() != null ? e.sellingPrice() : BigDecimal.ZERO).reversed();
            case "NAME_ASC" -> {
                Collator collator = Collator.getInstance(Locale.forLanguageTag("vi-VN"));
                yield (a, b) -> collator.compare(
                        a.name() != null ? a.name() : "",
                        b.name() != null ? b.name() : "");
            }
            default -> null;
        };
        entries.sort(secondary != null ? imageFirst.thenComparing(secondary) : imageFirst);
    }

    private String normalizeFilterValue(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty() || "ALL".equalsIgnoreCase(trimmed) || "Tất cả".equalsIgnoreCase(trimmed)) {
            return null;
        }
        return normalizeText(trimmed);
    }

    private String normalizeText(String input) {
        if (input == null || input.isBlank()) return "";
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
        return decomposed
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private UUID tryParseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
