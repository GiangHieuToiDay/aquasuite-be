package com.aquasuite.ims.service.purchasing.impl;

import com.aquasuite.ims.common.PageQuery;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.catalog.response.CatalogProductSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierStatusRequest;
import com.aquasuite.ims.dto.purchasing.request.UpsertSupplierProductRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierDeactivationCheckResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierDetailResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierProductResponse;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.inventory.SupplierProduct;
import com.aquasuite.ims.entity.inventory.SupplierProductId;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.purchasing.SupplierService;
import com.aquasuite.ims.util.PageableUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierServiceImpl implements SupplierService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "supplierCode", "supplierName", "status", "createdAt", "updatedAt"
    );
    private static final Set<PurchaseOrderStatus> ACTIVE_PO_STATUSES = Set.of(
            PurchaseOrderStatus.CONFIRMED,
            PurchaseOrderStatus.PARTIALLY_RECEIVED
    );
    private static final String AUTO_CANCEL_DRAFT_REASON =
            "Tự động hủy do ngừng hợp tác với nhà cung cấp";

    private final SupplierRepository supplierRepository;
    private final SupplierProductRepository supplierProductRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final CatalogLookupService catalogApi;
    private final IamQueryService iamApi;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<SupplierListItemResponse> listSuppliers(
            String keyword,
            SupplierStatus status,
            PageQuery pageQuery
    ) {
        Pageable pageable = PageableUtils.toPageable(
                pageQuery, ALLOWED_SORT_FIELDS, "supplierName", Sort.Direction.ASC);

        Specification<Supplier> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("supplierCode")), pattern),
                        cb.like(cb.lower(root.get("supplierName")), pattern),
                        cb.like(cb.lower(root.get("contactName")), pattern),
                        cb.like(cb.lower(root.get("phone")), pattern),
                        cb.like(cb.lower(root.get("taxCode")), pattern)
                ));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Supplier> page = supplierRepository.findAll(spec, pageable);
        List<UUID> supplierIds = page.getContent().stream()
                .map(Supplier::getSupplierId)
                .toList();

        if (supplierIds.isEmpty()) {
            return PageResponse.from(page, s -> toListItem(s, 0, 0, 0));
        }

        Map<UUID, Long> productCounts = supplierProductRepository.findByIdSupplierIdIn(supplierIds).stream()
                .collect(Collectors.groupingBy(sp -> sp.getId().getSupplierId(), Collectors.counting()));

        Map<UUID, List<PurchaseOrder>> posBySupplier = purchaseOrderRepository.findBySupplierIdIn(supplierIds).stream()
                .collect(Collectors.groupingBy(PurchaseOrder::getSupplierId));

        return PageResponse.from(page, supplier -> {
            List<PurchaseOrder> pos = posBySupplier.getOrDefault(supplier.getSupplierId(), List.of());
            int activeCount = (int) pos.stream()
                    .filter(po -> ACTIVE_PO_STATUSES.contains(po.getStatus()))
                    .count();
            int draftCount = (int) pos.stream()
                    .filter(po -> po.getStatus() == PurchaseOrderStatus.DRAFT)
                    .count();
            int suppliedCount = productCounts.getOrDefault(supplier.getSupplierId(), 0L).intValue();
            return toListItem(supplier, suppliedCount, activeCount, draftCount);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierDetailResponse getSupplierDetail(UUID supplierId) {
        Supplier supplier = findSupplierOrThrow(supplierId);
        return buildDetailResponse(supplier);
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierDeactivationCheckResponse checkDeactivation(UUID supplierId) {
        Supplier supplier = findSupplierOrThrow(supplierId);
        List<PurchaseOrder> pos = purchaseOrderRepository.findBySupplierId(supplierId);

        List<SupplierDeactivationCheckResponse.PoBrief> activePos = pos.stream()
                .filter(po -> ACTIVE_PO_STATUSES.contains(po.getStatus()))
                .sorted(Comparator.comparing(PurchaseOrder::getOrderDate).reversed())
                .map(this::toPoBrief)
                .toList();

        List<SupplierDeactivationCheckResponse.PoBrief> draftPos = pos.stream()
                .filter(po -> po.getStatus() == PurchaseOrderStatus.DRAFT)
                .sorted(Comparator.comparing(PurchaseOrder::getOrderDate).reversed())
                .map(this::toPoBrief)
                .toList();

        boolean canDeactivate = activePos.isEmpty();
        boolean requiresDraftConfirmation = canDeactivate && !draftPos.isEmpty();
        String blockedReason = canDeactivate
                ? null
                : "Không thể ngừng hợp tác vì nhà cung cấp đang có đơn mua hàng chưa hoàn thành: "
                + activePos.stream().map(SupplierDeactivationCheckResponse.PoBrief::poCode)
                .collect(Collectors.joining(", "));

        return SupplierDeactivationCheckResponse.builder()
                .supplierId(supplier.getSupplierId())
                .supplierCode(supplier.getSupplierCode())
                .supplierName(supplier.getSupplierName())
                .canDeactivate(canDeactivate)
                .requiresDraftConfirmation(requiresDraftConfirmation)
                .blockedReason(blockedReason)
                .activePos(activePos)
                .draftPos(draftPos)
                .build();
    }

    @Override
    @Transactional
    public SupplierDetailResponse createSupplier(CreateSupplierRequest request) {
        String normalizedCode = request.supplierCode().trim().toUpperCase(Locale.ROOT);
        if (supplierRepository.existsBySupplierCodeIgnoreCase(normalizedCode)) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_CODE_EXISTS, normalizedCode);
        }

        Supplier supplier = Supplier.builder()
                .supplierCode(normalizedCode)
                .supplierName(request.supplierName().trim())
                .contactName(trimToNull(request.contactName()))
                .phone(trimToNull(request.phone()))
                .email(trimToNull(request.email()))
                .address(trimToNull(request.address()))
                .taxCode(trimToNull(request.taxCode()))
                .status(SupplierStatus.ACTIVE)
                .build();

        Supplier saved = supplierRepository.save(supplier);
        log.info("Created supplier {} ({})", saved.getSupplierCode(), saved.getSupplierId());
        return buildDetailResponse(saved);
    }

    @Override
    @Transactional
    public SupplierDetailResponse updateSupplier(UUID supplierId, UpdateSupplierRequest request) {
        Supplier supplier = findSupplierOrThrow(supplierId);
        supplier.setSupplierName(request.supplierName().trim());
        supplier.setContactName(trimToNull(request.contactName()));
        supplier.setPhone(trimToNull(request.phone()));
        supplier.setEmail(trimToNull(request.email()));
        supplier.setAddress(trimToNull(request.address()));
        supplier.setTaxCode(trimToNull(request.taxCode()));

        Supplier saved = supplierRepository.save(supplier);
        log.info("Updated supplier {} ({})", saved.getSupplierCode(), saved.getSupplierId());
        return buildDetailResponse(saved);
    }

    @Override
    @Transactional
    public SupplierDetailResponse updateSupplierStatus(UUID supplierId, UpdateSupplierStatusRequest request) {
        Supplier supplier = findSupplierOrThrow(supplierId);
        SupplierStatus targetStatus = request.status();

        if (targetStatus == SupplierStatus.INACTIVE && supplier.getStatus() != SupplierStatus.INACTIVE) {
            List<PurchaseOrder> pos = purchaseOrderRepository.findBySupplierId(supplierId);

            List<PurchaseOrder> activePos = pos.stream()
                    .filter(po -> ACTIVE_PO_STATUSES.contains(po.getStatus()))
                    .toList();
            if (!activePos.isEmpty()) {
                throw new AppException(PurchasingErrorCode.SUPPLIER_HAS_ACTIVE_POS, joinPoCodes(activePos));
            }

            List<PurchaseOrder> draftPos = pos.stream()
                    .filter(po -> po.getStatus() == PurchaseOrderStatus.DRAFT)
                    .sorted(Comparator.comparing(PurchaseOrder::getPurchaseOrderId))
                    .toList();

            if (!draftPos.isEmpty()) {
                if (!request.confirmCancelDraftPos()) {
                    throw new AppException(
                            PurchasingErrorCode.SUPPLIER_HAS_DRAFT_POS_CONFIRM_REQUIRED,
                            joinPoCodes(draftPos));
                }

                UUID actorId = iamApi.getCurrentUserId();
                OffsetDateTime now = OffsetDateTime.now();
                List<PurchaseOrder> cancelledDrafts = new ArrayList<>();
                for (PurchaseOrder draft : draftPos) {
                    PurchaseOrder lockedPo = purchaseOrderRepository.findByIdForUpdate(draft.getPurchaseOrderId())
                            .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));
                    if (ACTIVE_PO_STATUSES.contains(lockedPo.getStatus())) {
                        throw new AppException(PurchasingErrorCode.SUPPLIER_HAS_ACTIVE_POS, lockedPo.getPoCode());
                    }
                    if (lockedPo.getStatus() == PurchaseOrderStatus.DRAFT) {
                        lockedPo.setStatus(PurchaseOrderStatus.CANCELLED);
                        lockedPo.setCancelledBy(actorId);
                        lockedPo.setCancelledAt(now);
                        lockedPo.setCancelReason(AUTO_CANCEL_DRAFT_REASON);
                        cancelledDrafts.add(lockedPo);
                    }
                }
                if (!cancelledDrafts.isEmpty()) {
                    purchaseOrderRepository.saveAll(cancelledDrafts);
                    log.info("Auto-cancelled {} draft PO(s) due to supplier {} deactivation",
                            cancelledDrafts.size(), supplier.getSupplierCode());
                }
            }
        }

        supplier.setStatus(targetStatus);
        Supplier saved = supplierRepository.save(supplier);
        log.info("Updated supplier {} status to {}", saved.getSupplierCode(), saved.getStatus());
        return buildDetailResponse(saved);
    }

    @Override
    @Transactional
    public SupplierProductResponse upsertSupplierProduct(UUID supplierId, UpsertSupplierProductRequest request) {
        findSupplierOrThrow(supplierId);
        CatalogProductSummaryDto product = catalogApi.getProductSummary(request.productId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PRODUCT_NOT_FOUND, request.productId()));

        SupplierProductId id = SupplierProductId.builder()
                .supplierId(supplierId)
                .productId(product.productId())
                .build();

        SupplierProduct entity = supplierProductRepository.findById(id)
                .orElseGet(() -> SupplierProduct.builder()
                        .id(id)
                        .createdAt(Instant.now())
                        .build());

        entity.setSupplierSku(trimToNull(request.supplierSku()));
        entity.setLastSupplyPrice(request.lastSupplyPrice());
        SupplierProduct saved = supplierProductRepository.save(entity);

        return toProductResponse(saved, product);
    }

    @Override
    @Transactional
    public void removeSupplierProduct(UUID supplierId, UUID productId) {
        findSupplierOrThrow(supplierId);
        SupplierProduct existing = supplierProductRepository.findByIdSupplierIdAndIdProductId(supplierId, productId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_PRODUCT_NOT_FOUND, productId));
        supplierProductRepository.delete(existing);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogProductSummaryDto> getActiveProductOptions() {
        return catalogApi.getActiveProducts();
    }

    private Supplier findSupplierOrThrow(UUID supplierId) {
        return supplierRepository.findById(supplierId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, supplierId));
    }

    private SupplierDetailResponse buildDetailResponse(Supplier supplier) {
        UUID supplierId = supplier.getSupplierId();
        List<SupplierProduct> links = supplierProductRepository.findByIdSupplierId(supplierId);
        List<UUID> productIds = links.stream().map(sp -> sp.getId().getProductId()).toList();
        Map<UUID, CatalogProductSummaryDto> productMap = catalogApi.getProductSummaries(productIds);

        List<SupplierProductResponse> products = links.stream()
                .map(sp -> toProductResponse(sp, productMap.get(sp.getId().getProductId())))
                .sorted(Comparator.comparing(
                        SupplierProductResponse::productName,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();

        List<PurchaseOrder> pos = purchaseOrderRepository.findBySupplierId(supplierId);
        int activePoCount = (int) pos.stream().filter(po -> ACTIVE_PO_STATUSES.contains(po.getStatus())).count();
        int draftPoCount = (int) pos.stream().filter(po -> po.getStatus() == PurchaseOrderStatus.DRAFT).count();

        return SupplierDetailResponse.builder()
                .supplierId(supplier.getSupplierId())
                .supplierCode(supplier.getSupplierCode())
                .supplierName(supplier.getSupplierName())
                .contactName(supplier.getContactName())
                .phone(supplier.getPhone())
                .email(supplier.getEmail())
                .address(supplier.getAddress())
                .taxCode(supplier.getTaxCode())
                .status(supplier.getStatus())
                .activePoCount(activePoCount)
                .draftPoCount(draftPoCount)
                .totalPoCount(pos.size())
                .createdAt(supplier.getCreatedAt())
                .updatedAt(supplier.getUpdatedAt())
                .products(products)
                .build();
    }

    private SupplierListItemResponse toListItem(
            Supplier supplier,
            int suppliedProductCount,
            int activePoCount,
            int draftPoCount
    ) {
        return SupplierListItemResponse.builder()
                .supplierId(supplier.getSupplierId())
                .supplierCode(supplier.getSupplierCode())
                .supplierName(supplier.getSupplierName())
                .contactName(supplier.getContactName())
                .phone(supplier.getPhone())
                .email(supplier.getEmail())
                .address(supplier.getAddress())
                .taxCode(supplier.getTaxCode())
                .status(supplier.getStatus())
                .suppliedProductCount(suppliedProductCount)
                .activePoCount(activePoCount)
                .draftPoCount(draftPoCount)
                .createdAt(supplier.getCreatedAt())
                .updatedAt(supplier.getUpdatedAt())
                .build();
    }

    private SupplierProductResponse toProductResponse(SupplierProduct sp, CatalogProductSummaryDto product) {
        return SupplierProductResponse.builder()
                .productId(sp.getId().getProductId())
                .productCode(product != null ? product.productCode() : null)
                .productName(product != null ? product.productName() : null)
                .productStatus(product != null ? product.status() : null)
                .supplierSku(sp.getSupplierSku())
                .lastSupplyPrice(sp.getLastSupplyPrice())
                .createdAt(sp.getCreatedAt())
                .build();
    }

    private SupplierDeactivationCheckResponse.PoBrief toPoBrief(PurchaseOrder po) {
        return SupplierDeactivationCheckResponse.PoBrief.builder()
                .purchaseOrderId(po.getPurchaseOrderId())
                .poCode(po.getPoCode())
                .status(po.getStatus())
                .orderDate(po.getOrderDate())
                .build();
    }

    private static String joinPoCodes(List<PurchaseOrder> pos) {
        return pos.stream()
                .map(PurchaseOrder::getPoCode)
                .collect(Collectors.joining(", "));
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
