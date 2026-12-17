package com.aquasuite.ims.service.catalog.impl;

import com.aquasuite.ims.service.catalog.BundleService;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.dto.catalog.response.CatalogBundleSummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogProductSummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogSkuSummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogBrandSummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogCategorySummaryDto;
import com.aquasuite.ims.dto.catalog.response.CatalogVariantWarrantyReferenceDto;
import com.aquasuite.ims.entity.catalog.Brand;
import com.aquasuite.ims.entity.catalog.Category;
import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.entity.catalog.ProductImage;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.enums.catalog.ProductStatus;
import com.aquasuite.ims.enums.catalog.ProductType;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.dto.catalog.response.BundleResponse;
import com.aquasuite.ims.repository.catalog.ProductImageRepository;
import com.aquasuite.ims.repository.catalog.ProductRepository;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.repository.catalog.BrandRepository;
import com.aquasuite.ims.repository.catalog.CategoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogLookupServiceImpl implements CatalogLookupService {

    private final ProductVariantRepository productVariantRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final BundleService bundleService;

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogSkuSummaryDto> getSkuSummary(UUID variantId) {
        if (variantId == null) return Optional.empty();
        return productVariantRepository.findById(variantId).map(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogSkuSummaryDto> getSkuSummaryBySku(String sku) {
        if (sku == null || sku.isBlank()) return Optional.empty();
        return productVariantRepository.findBySku(sku.trim()).map(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, CatalogSkuSummaryDto> getSkuSummaries(Collection<UUID> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) return Collections.emptyMap();
        return toDtosBatch(productVariantRepository.findAllById(variantIds)).stream()
                .collect(Collectors.toMap(CatalogSkuSummaryDto::variantId, dto -> dto, (a, b) -> a));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogBundleSummaryDto> getBundleSummary(UUID bundleId) {
        if (bundleId == null) return Optional.empty();
        try {
            BundleResponse bundle = bundleService.getBundleDetails(bundleId);
            if (bundle == null) return Optional.empty();

            List<CatalogBundleSummaryDto.CatalogBundleItemDto> items = bundle.items() == null ? List.of() :
                    bundle.items().stream()
                            .map(item -> CatalogBundleSummaryDto.CatalogBundleItemDto.builder()
                                    .variantId(item.variantId())
                                    .sku(item.sku())
                                    .variantName(item.name())
                                    .quantity(item.quantity())
                                    .sellingPrice(item.sellingPrice())
                                    .sellable(item.sellable())
                                    .build())
                            .toList();

            return Optional.of(CatalogBundleSummaryDto.builder()
                    .bundleId(bundle.bundleId())
                    .bundleCode(bundle.productCode())
                    .bundleName(bundle.name())
                    .packagePrice(bundle.packagePrice())
                    .status(bundle.productStatus())
                    .publicationStatus(bundle.publicationStatus())
                    .validFrom(bundle.validFrom())
                    .validUntil(bundle.validUntil())
                    .imageUrl(resolveBundleImageUrl(bundle.bundleId(), items))
                    .items(items)
                    .build());
        } catch (Exception ex) {
            log.warn("Bundle {} not found or error retrieving bundle: {}", bundleId, ex.getMessage());
            return Optional.empty();
        }
    }

    private String resolveBundleImageUrl(
            UUID bundleId,
            List<CatalogBundleSummaryDto.CatalogBundleItemDto> items
    ) {
        Optional<String> bundleImage = pickPrimaryImageUrl(productImageRepository.findByProductId(bundleId));
        if (bundleImage.isPresent()) {
            return bundleImage.get();
        }
        for (CatalogBundleSummaryDto.CatalogBundleItemDto item : items) {
            if (item.variantId() == null) continue;
            Optional<String> variantImage = pickPrimaryImageUrl(
                    productImageRepository.findByVariantId(item.variantId()));
            if (variantImage.isPresent()) {
                return variantImage.get();
            }
            Optional<ProductVariant> vOpt = productVariantRepository.findById(item.variantId());
            if (vOpt.isPresent() && vOpt.get().getProductId() != null) {
                Optional<String> parentImage = pickPrimaryImageUrl(
                        productImageRepository.findByProductId(vOpt.get().getProductId()));
                if (parentImage.isPresent()) {
                    return parentImage.get();
                }
            }
        }
        return null;
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Set<UUID> singleVariantProducts(Collection<UUID> productIds) {
        if (productIds.isEmpty()) return java.util.Set.of();
        var counts = new java.util.HashMap<UUID, Integer>();
        productVariantRepository.findByProductIdIn(productIds)
                .forEach(v -> counts.merge(v.getProductId(), 1, Integer::sum));
        counts.values().removeIf(count -> count != 1);
        return counts.keySet();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogSkuSummaryDto> getSkusByProductIds(Collection<UUID> productIds) {
        if (productIds == null || productIds.isEmpty()) return Collections.emptyList();
        List<ProductVariant> activeVariants = productVariantRepository.findByProductIdIn(productIds).stream()
                .filter(v -> v.getStatus() == VariantStatus.ACTIVE)
                .toList();
        return toDtosBatch(activeVariants);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> getVariantIdsByProductId(UUID productId) {
        if (productId == null) return Collections.emptyList();
        return productVariantRepository.findByProductId(productId).stream()
                .map(ProductVariant::getVariantId)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogSkuSummaryDto> getAllActiveSkus() {
        return toDtosBatch(productVariantRepository.findByStatus(VariantStatus.ACTIVE));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogBrandSummaryDto> getBrandSummary(UUID brandId) {
        if (brandId == null) return Optional.empty();
        return brandRepository.findById(brandId).map(this::toBrandDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogCategorySummaryDto> getCategorySummary(UUID categoryId) {
        if (categoryId == null) return Optional.empty();
        return categoryRepository.findById(categoryId).map(this::toCategoryDto);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogBrandSummaryDto> getActiveBrands() {
        return brandRepository.findAllActive().stream().map(this::toBrandDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogCategorySummaryDto> getActiveCategories() {
        return categoryRepository.findAllActive().stream().map(this::toCategoryDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogVariantWarrantyReferenceDto> getVariantsByWarrantyPolicyId(UUID warrantyPolicyId) {
        if (warrantyPolicyId == null) return Collections.emptyList();
        return productVariantRepository.findByWarrantyPolicyId(warrantyPolicyId).stream()
                .map(variant -> CatalogVariantWarrantyReferenceDto.builder()
                        .variantId(variant.getVariantId()).sku(variant.getSku())
                        .variantName(variant.getVariantName()).build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogProductSummaryDto> getProductSummary(UUID productId) {
        if (productId == null) return Optional.empty();
        return productRepository.findById(productId).map(this::toProductDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, CatalogProductSummaryDto> getProductSummaries(Collection<UUID> productIds) {
        if (productIds == null || productIds.isEmpty()) return Collections.emptyMap();
        return productRepository.findAllById(productIds).stream()
                .map(this::toProductDto)
                .collect(Collectors.toMap(CatalogProductSummaryDto::productId, dto -> dto));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogProductSummaryDto> getActiveProducts() {
        return productRepository.findAll().stream()
                .filter(p -> p.getStatus() == ProductStatus.ACTIVE
                        && (p.getProductType() == null || p.getProductType() == ProductType.NORMAL))
                .sorted(Comparator.comparing(Product::getProductName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .map(this::toProductDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UUID> getProductCategoryIds(Collection<UUID> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, UUID> map = new java.util.HashMap<>();
        for (Product product : productRepository.findAllById(productIds)) {
            if (product.getProductId() != null && product.getCategoryId() != null) {
                map.put(product.getProductId(), product.getCategoryId());
            }
        }
        return map;
    }

    private CatalogProductSummaryDto toProductDto(Product product) {
        return CatalogProductSummaryDto.builder()
                .productId(product.getProductId())
                .productCode(product.getProductCode())
                .productName(product.getProductName())
                .productType(product.getProductType() != null ? product.getProductType().name() : null)
                .status(product.getStatus() != null ? product.getStatus().name() : null)
                .build();
    }

    private CatalogBrandSummaryDto toBrandDto(Brand brand) {
        return CatalogBrandSummaryDto.builder().brandId(brand.getBrandId()).brandCode(brand.getBrandCode())
                .brandName(brand.getBrandName()).status(brand.getStatus().name()).build();
    }

    private CatalogCategorySummaryDto toCategoryDto(Category category) {
        return CatalogCategorySummaryDto.builder().categoryId(category.getCategoryId())
                .categoryCode(category.getCategoryCode()).categoryName(category.getCategoryName())
                .status(category.getStatus().name()).build();
    }

    private List<CatalogSkuSummaryDto> toDtosBatch(List<ProductVariant> variants) {
        if (variants == null || variants.isEmpty()) {
            return Collections.emptyList();
        }
        Set<UUID> productIds = variants.stream()
                .map(ProductVariant::getProductId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> variantIds = variants.stream()
                .map(ProductVariant::getVariantId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());

        Map<UUID, Product> productMap = productIds.isEmpty()
                ? Collections.emptyMap()
                : productRepository.findAllById(productIds).stream()
                        .collect(Collectors.toMap(Product::getProductId, p -> p, (a, b) -> a));

        Map<UUID, List<ProductImage>> variantImagesMap = variantIds.isEmpty()
                ? Collections.emptyMap()
                : productImageRepository.findByVariantIdIn(variantIds).stream()
                        .filter(img -> img.getVariantId() != null)
                        .collect(Collectors.groupingBy(ProductImage::getVariantId));

        Map<UUID, List<ProductImage>> productImagesMap = productIds.isEmpty()
                ? Collections.emptyMap()
                : productImageRepository.findByProductIdIn(productIds).stream()
                        .filter(img -> img.getProductId() != null)
                        .collect(Collectors.groupingBy(ProductImage::getProductId));

        return variants.stream().map(variant -> {
            Product product = variant.getProductId() != null ? productMap.get(variant.getProductId()) : null;
            String productName = product != null ? product.getProductName() : null;
            String productStatus = (product != null && product.getStatus() != null)
                    ? product.getStatus().name()
                    : null;

            String imageUrl = pickPrimaryImageUrl(variantImagesMap.get(variant.getVariantId()))
                    .or(() -> pickPrimaryImageUrl(productImagesMap.get(variant.getProductId())))
                    .orElse(null);

            return CatalogSkuSummaryDto.builder()
                    .variantId(variant.getVariantId())
                    .productId(variant.getProductId())
                    .sku(variant.getSku())
                    .variantName(variant.getVariantName())
                    .productName(productName)
                    .unit(variant.getUnit())
                    .sellingPrice(variant.getSellingPrice())
                    .costPrice(variant.getCostPrice())
                    .serialTracking(variant.getSerialTracking())
                    .status(variant.getStatus() != null ? variant.getStatus().name() : null)
                    .productStatus(productStatus)
                    .imageUrl(imageUrl)
                    .build();
        }).sorted(java.util.Comparator.comparingInt(
                dto -> (dto.imageUrl() != null && !dto.imageUrl().isBlank()) ? 0 : 1))
                .toList();
    }

    private CatalogSkuSummaryDto toDto(ProductVariant variant) {
        String productName = null;
        String productStatus = null;
        if (variant.getProductId() != null) {
            Optional<Product> productOpt = productRepository.findById(variant.getProductId());
            if (productOpt.isPresent()) {
                Product product = productOpt.get();
                productName = product.getProductName();
                productStatus = product.getStatus() != null ? product.getStatus().name() : null;
            }
        }

        String imageUrl = resolvePrimaryImageUrl(variant);

        return CatalogSkuSummaryDto.builder()
                .variantId(variant.getVariantId())
                .productId(variant.getProductId())
                .sku(variant.getSku())
                .variantName(variant.getVariantName())
                .productName(productName)
                .unit(variant.getUnit())
                .sellingPrice(variant.getSellingPrice())
                .costPrice(variant.getCostPrice())
                .serialTracking(variant.getSerialTracking())
                .status(variant.getStatus() != null ? variant.getStatus().name() : null)
                .productStatus(productStatus)
                .imageUrl(imageUrl)
                .build();
    }

    private String resolvePrimaryImageUrl(ProductVariant variant) {
        if (variant.getVariantId() != null) {
            Optional<String> variantImage = pickPrimaryImageUrl(
                    productImageRepository.findByVariantId(variant.getVariantId()));
            if (variantImage.isPresent()) {
                return variantImage.get();
            }
        }
        if (variant.getProductId() != null) {
            return pickPrimaryImageUrl(productImageRepository.findByProductId(variant.getProductId()))
                    .orElse(null);
        }
        return null;
    }

    private Optional<String> pickPrimaryImageUrl(List<ProductImage> images) {
        if (images == null || images.isEmpty()) {
            return Optional.empty();
        }
        return images.stream()
                .sorted(Comparator
                        .comparing(ProductImage::getIsPrimary, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(ProductImage::getSortOrder, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(ProductImage::getImageUrl)
                .filter(url -> url != null && !url.isBlank())
                .findFirst();
    }
}
