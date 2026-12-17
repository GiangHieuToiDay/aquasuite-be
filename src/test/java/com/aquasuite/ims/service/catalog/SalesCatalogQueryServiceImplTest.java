package com.aquasuite.ims.service.catalog;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.BundleResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogDetailResponse;
import com.aquasuite.ims.dto.catalog.response.SalesCatalogPageResponse;
import com.aquasuite.ims.dto.inventory.response.StockSummaryDto;
import com.aquasuite.ims.entity.catalog.Brand;
import com.aquasuite.ims.entity.catalog.Category;
import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.entity.catalog.ProductImage;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.enums.catalog.ProductStatus;
import com.aquasuite.ims.enums.catalog.ProductType;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.repository.catalog.BrandRepository;
import com.aquasuite.ims.repository.catalog.CategoryRepository;
import com.aquasuite.ims.repository.catalog.ProductImageRepository;
import com.aquasuite.ims.repository.catalog.ProductRepository;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.service.catalog.impl.SalesCatalogQueryServiceImpl;
import com.aquasuite.ims.service.inventory.InventoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalesCatalogQueryServiceImplTest {

    @Mock private ProductVariantRepository variantRepository;
    @Mock private ProductRepository productRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private BrandRepository brandRepository;
    @Mock private ProductImageRepository imageRepository;
    @Mock private InventoryService inventoryApi;
    @Mock private BundleService bundleService;

    @InjectMocks
    private SalesCatalogQueryServiceImpl queryService;

    private UUID catId;
    private UUID brandId;
    private UUID productId;
    private List<ProductVariant> variants;

    @BeforeEach
    void setUp() {
        catId = UUID.randomUUID();
        brandId = UUID.randomUUID();
        productId = UUID.randomUUID();
        variants = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            variants.add(ProductVariant.builder()
                    .variantId(UUID.randomUUID())
                    .productId(productId)
                    .sku(String.format("SKU-%02d", i))
                    .variantName("Bồn cầu TOTO #" + i)
                    .unit("Cái")
                    .sellingPrice(BigDecimal.valueOf(1_000_000L * i))
                    .status(VariantStatus.ACTIVE)
                    .build());
        }
    }

    @Test
    void getPagedCatalogReturnsTwelveItemsPerPageAndOnlyQueriesImagesForCurrentPage() {
        when(variantRepository.findByStatus(VariantStatus.ACTIVE)).thenReturn(variants);
        when(productRepository.findAllById(anyCollection())).thenReturn(List.of(
                Product.builder().productId(productId).categoryId(catId).brandId(brandId)
                        .productType(ProductType.NORMAL).status(ProductStatus.ACTIVE).build()));
        when(categoryRepository.findAll()).thenReturn(List.of(
                Category.builder().categoryId(catId).categoryName("Bồn cầu").build()));
        when(brandRepository.findAll()).thenReturn(List.of(
                Brand.builder().brandId(brandId).brandName("TOTO").build()));
        when(bundleService.getBundleList(any())).thenReturn(PageResponse.of(List.<BundleResponse>of(), 0, 100, 0, 0));
        when(inventoryApi.getStockSummaries(anyCollection())).thenReturn(Map.of(
                variants.get(0).getVariantId(), StockSummaryDto.builder().availableQty(BigDecimal.TEN).build()));
        when(imageRepository.findByVariantIdIn(anyCollection())).thenReturn(List.of());
        when(imageRepository.findByProductIdIn(anyCollection())).thenReturn(List.of(
                ProductImage.builder().productId(productId).isPrimary(true).imageUrl("https://img.example/1.jpg").build()));

        SalesCatalogPageResponse page0 = queryService.getPagedCatalog(
                "PRODUCT", null, null, null, "ALL", false, "RECOMMENDED", 0, 12);

        assertEquals(12, page0.items().size());
        assertEquals(15, page0.totalElements());
        assertEquals(2, page0.totalPages());
        assertEquals(15, page0.totalRegularCount());
        assertEquals(4, page0.featuredItems().size());
        verify(imageRepository, never()).findAll();

        SalesCatalogPageResponse page1 = queryService.getPagedCatalog(
                "PRODUCT", "bon cau", "TOTO", null, "OVER_10M", false, "PRICE_DESC", 1, 12);
        // Variants 11..15 have sellingPrice > 10M (5 items) -> page 1 is empty
        assertEquals(0, page1.items().size());
        assertEquals(5, page1.totalElements());
    }

    @Test
    void getCatalogItemDetailResolvesByIdOrSku() {
        when(variantRepository.findByStatus(VariantStatus.ACTIVE)).thenReturn(variants.subList(0, 3));
        when(productRepository.findAllById(anyCollection())).thenReturn(List.of(
                Product.builder().productId(productId).categoryId(catId).brandId(brandId)
                        .productType(ProductType.NORMAL).status(ProductStatus.ACTIVE).build()));
        when(categoryRepository.findAll()).thenReturn(List.of(
                Category.builder().categoryId(catId).categoryName("Bồn cầu").build()));
        when(brandRepository.findAll()).thenReturn(List.of(
                Brand.builder().brandId(brandId).brandName("TOTO").build()));
        when(bundleService.getBundleList(any())).thenReturn(PageResponse.of(List.<BundleResponse>of(), 0, 100, 0, 0));
        when(inventoryApi.getStockSummaries(anyCollection())).thenReturn(Map.of());
        when(imageRepository.findByVariantIdIn(anyCollection())).thenReturn(List.of());
        when(imageRepository.findByProductIdIn(anyCollection())).thenReturn(List.of());

        SalesCatalogDetailResponse detail = queryService.getCatalogItemDetail("sku-01");

        assertNotNull(detail.item());
        assertEquals("SKU-01", detail.item().sku());
        assertEquals(2, detail.relatedItems().size());
    }

    @Test
    void getPagedCatalogPlacesItemsWithImagesBeforeItemsWithoutImagesAcrossSortsAndPages() {
        UUID prodNoImg1 = UUID.randomUUID();
        UUID prodNoImg2 = UUID.randomUUID();
        UUID prodWithVarImg = UUID.randomUUID();
        UUID prodWithProdImg = UUID.randomUUID();

        ProductVariant noImgCheap = ProductVariant.builder()
                .variantId(UUID.randomUUID()).productId(prodNoImg1).sku("NOIMG-A")
                .variantName("Alpha Không Ảnh").unit("Cái").sellingPrice(new BigDecimal("100000"))
                .status(VariantStatus.ACTIVE).build();
        ProductVariant noImgExpensive = ProductVariant.builder()
                .variantId(UUID.randomUUID()).productId(prodNoImg2).sku("NOIMG-Z")
                .variantName("Zeta Không Ảnh").unit("Cái").sellingPrice(new BigDecimal("9000000"))
                .status(VariantStatus.ACTIVE).build();
        ProductVariant withVarImg = ProductVariant.builder()
                .variantId(UUID.randomUUID()).productId(prodWithVarImg).sku("IMG-B")
                .variantName("Beta Có Ảnh Biến Thể").unit("Cái").sellingPrice(new BigDecimal("3000000"))
                .status(VariantStatus.ACTIVE).build();
        ProductVariant withProdImg = ProductVariant.builder()
                .variantId(UUID.randomUUID()).productId(prodWithProdImg).sku("IMG-M")
                .variantName("Mu Có Ảnh Sản Phẩm").unit("Cái").sellingPrice(new BigDecimal("5000000"))
                .status(VariantStatus.ACTIVE).build();

        when(variantRepository.findByStatus(VariantStatus.ACTIVE))
                .thenReturn(List.of(noImgCheap, noImgExpensive, withVarImg, withProdImg));
        when(productRepository.findAllById(anyCollection())).thenReturn(List.of(
                Product.builder().productId(prodNoImg1).categoryId(catId).brandId(brandId)
                        .productType(ProductType.NORMAL).status(ProductStatus.ACTIVE).build(),
                Product.builder().productId(prodNoImg2).categoryId(catId).brandId(brandId)
                        .productType(ProductType.NORMAL).status(ProductStatus.ACTIVE).build(),
                Product.builder().productId(prodWithVarImg).categoryId(catId).brandId(brandId)
                        .productType(ProductType.NORMAL).status(ProductStatus.ACTIVE).build(),
                Product.builder().productId(prodWithProdImg).categoryId(catId).brandId(brandId)
                        .productType(ProductType.NORMAL).status(ProductStatus.ACTIVE).build()
        ));
        when(categoryRepository.findAll()).thenReturn(List.of(
                Category.builder().categoryId(catId).categoryName("Bồn cầu").build()));
        when(brandRepository.findAll()).thenReturn(List.of(
                Brand.builder().brandId(brandId).brandName("TOTO").build()));
        when(bundleService.getBundleList(any())).thenReturn(PageResponse.of(List.<BundleResponse>of(), 0, 100, 0, 0));
        when(inventoryApi.getStockSummaries(anyCollection())).thenReturn(Map.of());
        when(imageRepository.findDistinctVariantIdsWithImage()).thenReturn(Set.of(withVarImg.getVariantId()));
        when(imageRepository.findDistinctProductIdsWithImage()).thenReturn(Set.of(prodWithProdImg));
        when(imageRepository.findByVariantIdIn(anyCollection())).thenReturn(List.of(
                ProductImage.builder().variantId(withVarImg.getVariantId()).productId(prodWithVarImg)
                        .isPrimary(true).imageUrl("https://img.example/var.jpg").build()));
        when(imageRepository.findByProductIdIn(anyCollection())).thenReturn(List.of(
                ProductImage.builder().productId(prodWithProdImg)
                        .isPrimary(true).imageUrl("https://img.example/prod.jpg").build()));

        // Page 0 (size 2) under PRICE_ASC: must contain ONLY the 2 imaged items ordered by price asc
        SalesCatalogPageResponse priceAscPage0 = queryService.getPagedCatalog(
                "PRODUCT", null, null, null, "ALL", false, "PRICE_ASC", 0, 2);
        assertEquals(List.of("IMG-B", "IMG-M"),
                priceAscPage0.items().stream().map(i -> i.sku()).toList());

        // Page 1 (size 2) under PRICE_ASC: must contain ONLY the 2 non-imaged items ordered by price asc
        SalesCatalogPageResponse priceAscPage1 = queryService.getPagedCatalog(
                "PRODUCT", null, null, null, "ALL", false, "PRICE_ASC", 1, 2);
        assertEquals(List.of("NOIMG-A", "NOIMG-Z"),
                priceAscPage1.items().stream().map(i -> i.sku()).toList());

        // RECOMMENDED preserves relative order inside each group, imaged group first
        SalesCatalogPageResponse recommended = queryService.getPagedCatalog(
                "PRODUCT", null, null, null, "ALL", false, "RECOMMENDED", 0, 12);
        assertEquals(List.of("IMG-B", "IMG-M", "NOIMG-A", "NOIMG-Z"),
                recommended.items().stream().map(i -> i.sku()).toList());

        // Featured spotlight also prioritizes imaged items first
        assertEquals("IMG-B", recommended.featuredItems().get(0).sku());
        assertEquals("IMG-M", recommended.featuredItems().get(1).sku());

        // PRICE_DESC still keeps imaged items ahead of NOIMG-Z (9M)
        SalesCatalogPageResponse priceDesc = queryService.getPagedCatalog(
                "PRODUCT", null, null, null, "ALL", false, "PRICE_DESC", 0, 12);
        assertEquals(List.of("IMG-M", "IMG-B", "NOIMG-Z", "NOIMG-A"),
                priceDesc.items().stream().map(i -> i.sku()).toList());
    }
}
