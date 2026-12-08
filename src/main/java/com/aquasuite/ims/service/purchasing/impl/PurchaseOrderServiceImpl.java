package com.aquasuite.ims.service.purchasing.impl;

import com.aquasuite.ims.dto.purchasing.response.ReceivableItemView;
import com.aquasuite.ims.dto.purchasing.response.ReceivablePurchaseOrderView;

import com.aquasuite.ims.service.catalog.CatalogLookupService;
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
import com.aquasuite.ims.exception.purchasing.PurchasingErrorCode;
import com.aquasuite.ims.dto.purchasing.request.ApplyQuotationToPoRequest;
import com.aquasuite.ims.dto.purchasing.request.CancelPurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.ClosePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.CreatePoFromContractRequest;
import com.aquasuite.ims.dto.purchasing.request.CreatePoFromQuotationRequest;
import com.aquasuite.ims.dto.purchasing.request.CreatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.request.PurchaseOrderFilterRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdatePurchaseOrderRequest;
import com.aquasuite.ims.dto.purchasing.response.ApplyContractResultResponse;
import com.aquasuite.ims.dto.purchasing.response.ApplyQuotationResultResponse;
import com.aquasuite.ims.dto.purchasing.response.LowStockSuggestionResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderListItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderReceiptItemResponse;
import com.aquasuite.ims.dto.purchasing.response.PurchaseOrderResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierItemOptionResponse;
import com.aquasuite.ims.entity.purchasing.QuotationRequest;
import com.aquasuite.ims.entity.purchasing.QuotationRequestItem;
import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.entity.purchasing.SupplierContractItem;
import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.entity.purchasing.SupplierQuotationItem;
import com.aquasuite.ims.enums.purchasing.PoPriceSource;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierContractRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.service.purchasing.QuotationRequestService;
import com.aquasuite.ims.service.purchasing.helper.ContractPriceResolver;
import com.aquasuite.ims.service.purchasing.helper.ContractUsageQuery;
import com.aquasuite.ims.service.purchasing.helper.PoCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderCalculator;
import com.aquasuite.ims.service.purchasing.helper.PurchaseOrderPdfService;
import com.aquasuite.ims.service.purchasing.helper.QuotationPriceResolver;
import com.aquasuite.ims.service.purchasing.PurchaseOrderService;
import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.exception.AppException;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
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
    private final SupplierQuotationRepository supplierQuotationRepository;
    private final QuotationRequestRepository quotationRequestRepository;
    private final QuotationRequestService rfqService;
    private final QuotationPriceResolver quotationPriceResolver;
    private Clock purchasingClock = Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));
    private SupplierContractRepository supplierContractRepository;
    private ContractPriceResolver contractPriceResolver;
    private ContractUsageQuery contractUsageQuery;

    @Autowired(required = false)
    public void setPurchasingClock(
            @org.springframework.beans.factory.annotation.Qualifier("purchasingClock") Clock purchasingClock) {
        if (purchasingClock != null) {
            this.purchasingClock = purchasingClock;
        }
    }

    @Autowired(required = false)
    public void setSupplierContractRepository(SupplierContractRepository supplierContractRepository) {
        this.supplierContractRepository = supplierContractRepository;
    }

    @Autowired(required = false)
    public void setContractPriceResolver(ContractPriceResolver contractPriceResolver) {
        this.contractPriceResolver = contractPriceResolver;
    }

    @Autowired(required = false)
    public void setContractUsageQuery(ContractUsageQuery contractUsageQuery) {
        this.contractUsageQuery = contractUsageQuery;
    }

    public PurchaseOrderServiceImpl(
            PurchaseOrderRepository purchaseOrderRepository,
            PurchaseOrderItemRepository purchaseOrderItemRepository,
            SupplierRepository supplierRepository,
            SupplierProductRepository supplierProductRepository,
            CatalogLookupService catalogApi,
            InventoryService inventoryApi,
            IamQueryService iamApi,
            PoCodeGenerator poCodeGenerator,
            PurchaseOrderCalculator calculator,
            PurchaseOrderPdfService pdfService) {
        this(purchaseOrderRepository, purchaseOrderItemRepository, supplierRepository,
                supplierProductRepository, catalogApi, inventoryApi, iamApi,
                poCodeGenerator, calculator, pdfService, null, null, null, new QuotationPriceResolver());
    }

    @Autowired
    public PurchaseOrderServiceImpl(
            PurchaseOrderRepository purchaseOrderRepository,
            PurchaseOrderItemRepository purchaseOrderItemRepository,
            SupplierRepository supplierRepository,
            SupplierProductRepository supplierProductRepository,
            CatalogLookupService catalogApi,
            InventoryService inventoryApi,
            IamQueryService iamApi,
            PoCodeGenerator poCodeGenerator,
            PurchaseOrderCalculator calculator,
            PurchaseOrderPdfService pdfService,
            SupplierQuotationRepository supplierQuotationRepository,
            QuotationRequestRepository quotationRequestRepository,
            QuotationRequestService rfqService,
            QuotationPriceResolver quotationPriceResolver) {
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.purchaseOrderItemRepository = purchaseOrderItemRepository;
        this.supplierRepository = supplierRepository;
        this.supplierProductRepository = supplierProductRepository;
        this.catalogApi = catalogApi;
        this.inventoryApi = inventoryApi;
        this.iamApi = iamApi;
        this.poCodeGenerator = poCodeGenerator;
        this.calculator = calculator;
        this.pdfService = pdfService;
        this.supplierQuotationRepository = supplierQuotationRepository;
        this.quotationRequestRepository = quotationRequestRepository;
        this.rfqService = rfqService;
        this.quotationPriceResolver = quotationPriceResolver != null ? quotationPriceResolver
                : new QuotationPriceResolver();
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

        if (request.getExpectedDate() != null && request.getExpectedDate().isBefore(LocalDate.now(purchasingClock))) {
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
                .warehouseCode(request.getWarehouseCode() != null && !request.getWarehouseCode().isBlank()

                        ? request.getWarehouseCode().trim()
                        : "WH_MAIN")
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(LocalDate.now(purchasingClock))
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
                    .unitCost(null)
                    .lineTotal(null)
                    .sortOrder(sortOrder++)
                    .build();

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
        List<String> warnings = Collections.emptyList();
        if (po.getSupplierContractId() != null
                && po.getStatus() == PurchaseOrderStatus.DRAFT
                && supplierContractRepository != null) {
            SupplierContract contract = supplierContractRepository.findById(po.getSupplierContractId()).orElse(null);
            warnings = computeContractWarnings(contract, po, po.getTotalAmount());
        }
        return mapToDetailResponse(po, supplier, warnings);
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

        if (request.getExpectedDate() != null && po.getOrderDate() != null
                && request.getExpectedDate().isBefore(po.getOrderDate())) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Ngày dự kiến nhận không được trước ngày đặt hàng");
        }

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_ITEMS_EMPTY);
        }

        boolean isContractPo = po.getSupplierContractId() != null;
        SupplierContract linkedContract = (isContractPo && supplierContractRepository != null)
                ? supplierContractRepository.findById(po.getSupplierContractId()).orElse(null)
                : null;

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

            PurchaseOrderItem existingItem = existingItemsByVariant.get(itemReq.getVariantId());

            if (isContractPo) {
                ContractPriceResolver.ResolvedContractMatch contractMatch = null;
                if (linkedContract != null && contractPriceResolver != null) {
                    ContractPriceResolver.ContractLineResolution resolution =
                            contractPriceResolver.resolveForVariant(linkedContract, skuDto.variantId());
                    if (resolution.match().isEmpty()) {
                        throw new AppException(PurchasingErrorCode.PO_CONTRACT_SKU_NOT_ALLOWED, skuDto.sku());
                    }
                    contractMatch = resolution.match().get();
                } else if (existingItem == null) {
                    throw new AppException(PurchasingErrorCode.PO_CONTRACT_SKU_NOT_ALLOWED, skuDto.sku());
                }

                // Khóa đơn giá hợp đồng: bỏ qua mọi unitCost client gửi lên
                BigDecimal lockedUnitCost = (existingItem != null && existingItem.getUnitCost() != null)
                        ? existingItem.getUnitCost()
                        : (contractMatch != null ? contractMatch.resolvedUnitCost() : null);
                UUID sourceContractItemId = (existingItem != null && existingItem.getSourceContractItemId() != null)
                        ? existingItem.getSourceContractItemId()
                        : (contractMatch != null ? contractMatch.sourceItem().getSupplierContractItemId() : null);

                BigDecimal lineTotal = lockedUnitCost != null
                        ? calculator.calculateLineTotal(itemReq.getQuantity(), lockedUnitCost)
                        : null;
                if (lineTotal != null) {
                    totalAmount = totalAmount.add(lineTotal);
                }

                if (existingItem != null) {
                    existingItem.setPriceSource(PoPriceSource.CONTRACT);
                    existingItem.setSourceContractItemId(sourceContractItemId);
                    existingItem.setQuantityOrdered(itemReq.getQuantity());
                    existingItem.setUnitCost(lockedUnitCost);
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
                            .unitCost(lockedUnitCost)
                            .lineTotal(lineTotal)
                            .priceSource(PoPriceSource.CONTRACT)
                            .sourceContractItemId(sourceContractItemId)
                            .sortOrder(sortOrder++)
                            .build();
                    po.addItem(newItem);
                }
                updatedVariantIds.add(itemReq.getVariantId());
                continue;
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

            if (existingItem != null) {
                boolean unitCostChanged = existingItem.getUnitCost() == null
                        ? unitCost != null
                        : unitCost == null || existingItem.getUnitCost().compareTo(unitCost) != 0;
                if (existingItem.getPriceSource() == PoPriceSource.QUOTATION && unitCostChanged) {
                    existingItem.setPriceSource(PoPriceSource.MANUAL);
                    existingItem.setSourceQuotationItemId(null);
                }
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
        Supplier supplier = supplierRepository.findById(po.getSupplierId()).orElse(null);
        List<String> warnings = isContractPo
                ? computeContractWarnings(linkedContract, updatedPo, totalAmount)
                : Collections.emptyList();
        return mapToDetailResponse(updatedPo, supplier, warnings);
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

        Set<UUID> createdByIds = page.getContent().stream()
                .map(PurchaseOrder::getCreatedBy)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> userNameMap = new HashMap<>();
        for (UUID uid : createdByIds) {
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
                    .supplierQuotationId(po.getSupplierQuotationId())
                    .supplierContractId(po.getSupplierContractId())
                    .paymentType(po.getPaymentType())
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
    public PurchaseOrderResponse confirmPurchaseOrder(UUID purchaseOrderId) {
        log.info("Confirming PO: {}", purchaseOrderId);

        PurchaseOrder initialPo = purchaseOrderRepository.findById(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));

        if (initialPo.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.PO_CANNOT_CONFIRM_STATUS);
        }

        SupplierContract lockedContract = null;
        final PurchaseOrder po;
        if (initialPo.getSupplierContractId() != null) {
            if (supplierContractRepository == null || contractPriceResolver == null || contractUsageQuery == null) {
                throw new IllegalStateException("Contract dependencies are not configured");
            }
            // Thứ tự khóa cố định: PO trước -> Hợp đồng sau để tránh deadlock
            po = purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                    .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));
            if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
                throw new AppException(PurchasingErrorCode.PO_CANNOT_CONFIRM_STATUS);
            }
            final UUID contractId = po.getSupplierContractId();
            lockedContract = supplierContractRepository.findByIdForUpdate(contractId)
                    .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, contractId));
            if (!Objects.equals(po.getSupplierId(), lockedContract.getSupplierId())) {
                throw new AppException(PurchasingErrorCode.PO_CONTRACT_NOT_EFFECTIVE, "SUPPLIER_MISMATCH");
            }
            contractPriceResolver.assertContractUsableForPo(lockedContract, LocalDate.now(purchasingClock));
        } else {
            po = initialPo;
        }

        final UUID supplierId = po.getSupplierId();
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, supplierId));

        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        if (po.getItems() == null || po.getItems().isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_ITEMS_EMPTY);
        }

        List<UUID> variantIds = po.getItems().stream().map(PurchaseOrderItem::getVariantId).toList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(variantIds);

        // Kiểm tra lại hiệu lực báo giá liên kết lúc Confirm (phòng báo giá hết hạn
        // hoặc bị lưu trữ trong lúc PO còn nháp)
        SupplierQuotation linkedQuotation = revalidateLinkedQuotationOnConfirm(po);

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

        if (lockedContract != null) {
            validateContractCapOnConfirm(lockedContract, po, totalAmount);
        }

        po.setTotalAmount(totalAmount);
        po.setStatus(PurchaseOrderStatus.CONFIRMED);
        //
        po.setConfirmedBy(iamApi.getCurrentUserId());
        po.setConfirmedAt(OffsetDateTime.now());
        //

        PurchaseOrder confirmedPo = purchaseOrderRepository.save(po);
        syncSupplierProductsFromConfirmedPo(po.getSupplierId(), po.getItems(), skuMap);

        if (linkedQuotation != null && linkedQuotation.getRfqId() != null && rfqService != null) {
            rfqService.closeWhenPoConfirmed(linkedQuotation.getRfqId());
        }

        //
        log.info("PO confirmed successfully: {}", confirmedPo.getPoCode());
        return mapToDetailResponse(confirmedPo, supplier);
        //

    }

    private SupplierQuotation revalidateLinkedQuotationOnConfirm(PurchaseOrder po) {
        boolean hasQuotationSourcedItem = po.getItems().stream()
                .anyMatch(
                        it -> it.getPriceSource() == PoPriceSource.QUOTATION || it.getSourceQuotationItemId() != null);
        if (po.getSupplierQuotationId() == null && !hasQuotationSourcedItem) {
            return null;
        }
        if (supplierQuotationRepository == null || po.getSupplierQuotationId() == null) {
            return null;
        }
        SupplierQuotation sq = supplierQuotationRepository.findById(po.getSupplierQuotationId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_QUOTATION_NO_LONGER_VALID));
        if (sq.getStatus() != SupplierQuotationStatus.ACCEPTED
                || (sq.getValidUntil() != null && sq.getValidUntil().isBefore(LocalDate.now(purchasingClock)))) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_NO_LONGER_VALID);
        }
        return sq;
    }

    @Override
    @Transactional
    public ApplyQuotationResultResponse createDraftFromQuotation(CreatePoFromQuotationRequest request) {
        if (supplierQuotationRepository == null) {
            throw new IllegalStateException("SupplierQuotationRepository is not configured");
        }
        SupplierQuotation sq = supplierQuotationRepository.findById(request.getSupplierQuotationId())
                .orElseThrow(
                        () -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, request.getSupplierQuotationId()));

        quotationPriceResolver.assertQuotationUsableForPo(sq, LocalDate.now(purchasingClock));

        if (purchaseOrderRepository.existsBySupplierQuotationIdAndStatusNot(
                sq.getSupplierQuotationId(), PurchaseOrderStatus.CANCELLED)) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_ALREADY_LINKED);
        }

        Supplier supplier = supplierRepository.findById(sq.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, sq.getSupplierId()));
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        List<CreatePoFromQuotationRequest.PoQuotationLineRequest> lineRequests = (request.getItems() != null
                && !request.getItems().isEmpty())
                        ? request.getItems()
                        : buildDefaultLinesFromQuotation(sq);

        if (lineRequests.isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_NO_APPLICABLE_ITEMS);
        }

        Set<UUID> seenVariants = new HashSet<>();
        List<UUID> requestedVariantIds = new ArrayList<>();
        for (CreatePoFromQuotationRequest.PoQuotationLineRequest line : lineRequests) {
            if (!seenVariants.add(line.getVariantId())) {
                throw new AppException(PurchasingErrorCode.DUPLICATE_SKU_IN_PO, line.getVariantId());
            }
            requestedVariantIds.add(line.getVariantId());
        }

        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(requestedVariantIds);
        String warehouseCode = (request.getWarehouseCode() != null && !request.getWarehouseCode().isBlank())
                ? request.getWarehouseCode().trim()
                : "WH_MAIN";

        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode(poCodeGenerator.generatePoCode())
                .supplierId(supplier.getSupplierId())
                .supplierQuotationId(sq.getSupplierQuotationId())
                .warehouseCode(warehouseCode)
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(LocalDate.now(purchasingClock))
                .expectedDate(request.getExpectedDate() != null
                        ? request.getExpectedDate()
                        : (sq.getLeadTimeDays() != null ? LocalDate.now(purchasingClock).plusDays(sq.getLeadTimeDays())
                                : null))
                .note(request.getNote() != null ? request.getNote().trim() : null)
                .createdBy(iamApi.getCurrentUserId())
                .build();

        List<ApplyQuotationResultResponse.AppliedQuotationItemInfo> applied = new ArrayList<>();
        List<ApplyQuotationResultResponse.SkippedQuotationItemInfo> skipped = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;
        int sortOrder = 0;

        for (CreatePoFromQuotationRequest.PoQuotationLineRequest line : lineRequests) {
            CatalogSkuSummaryDto skuDto = skuMap.get(line.getVariantId());
            if (skuDto == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, line.getVariantId());
            }
            String unit = (skuDto.unit() != null && !skuDto.unit().isBlank()) ? skuDto.unit() : "cái";
            if (!calculator.isValidQuantity(line.getQuantity(), unit)) {
                throw new AppException(PurchasingErrorCode.INVALID_QUANTITY, skuDto.sku());
            }

            QuotationPriceResolver.LineResolution res = quotationPriceResolver.resolveForVariant(
                    sq, skuDto.variantId(), line.getQuantity());
            if (res.match().isEmpty()) {
                skipped.add(ApplyQuotationResultResponse.SkippedQuotationItemInfo.builder()
                        .variantId(skuDto.variantId())
                        .sku(skuDto.sku())
                        .reason(res.skipReason())
                        .build());
                continue;
            }

            QuotationPriceResolver.ResolvedMatch match = res.match().get();
            BigDecimal lineTotal = calculator.calculateLineTotal(line.getQuantity(), match.resolvedUnitCost());
            totalAmount = totalAmount.add(lineTotal);

            po.addItem(PurchaseOrderItem.builder()
                    .variantId(skuDto.variantId())
                    .sku(skuDto.sku())
                    .productName(skuDto.productName() != null ? skuDto.productName() : skuDto.variantName())
                    .unit(unit)
                    .quantityOrdered(line.getQuantity())
                    .quantityReceived(BigDecimal.ZERO)
                    .unitCost(match.resolvedUnitCost())
                    .lineTotal(lineTotal)
                    .sourceQuotationItemId(match.sourceItem().getSupplierQuotationItemId())
                    .priceSource(PoPriceSource.QUOTATION)
                    .sortOrder(sortOrder++)
                    .build());

            applied.add(ApplyQuotationResultResponse.AppliedQuotationItemInfo.builder()
                    .variantId(skuDto.variantId())
                    .sku(skuDto.sku())
                    .sourceQuotationItemId(match.sourceItem().getSupplierQuotationItemId())
                    .resolvedUnitCost(match.resolvedUnitCost())
                    .appliedMinQty(match.sourceItem().getMinQty())
                    .build());
        }

        if (applied.isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_NO_APPLICABLE_ITEMS);
        }

        po.setTotalAmount(totalAmount);
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        return ApplyQuotationResultResponse.builder()
                .purchaseOrder(mapToDetailResponse(saved, supplier))
                .appliedItems(applied)
                .skippedItems(skipped)
                .build();
    }

    @Override
    @Transactional
    public ApplyContractResultResponse createDraftFromContract(CreatePoFromContractRequest request) {
        if (supplierContractRepository == null || contractPriceResolver == null) {
            throw new IllegalStateException("Contract dependencies are not configured");
        }
        SupplierContract contract = supplierContractRepository.findById(request.getSupplierContractId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SC_NOT_FOUND, request.getSupplierContractId()));
        LocalDate today = LocalDate.now(purchasingClock);
        contractPriceResolver.assertContractUsableForPo(contract, today);

        Supplier supplier = supplierRepository.findById(contract.getSupplierId())
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, contract.getSupplierId()));
        if (supplier.getStatus() != SupplierStatus.ACTIVE) {
            throw new AppException(PurchasingErrorCode.SUPPLIER_NOT_ACTIVE, supplier.getSupplierName());
        }

        // Gộp dòng trùng variantId theo đúng rule tạo PO từ hợp đồng
        Map<UUID, BigDecimal> mergedQtyByVariant = new LinkedHashMap<>();
        for (CreatePoFromContractRequest.PoContractLineRequest line : request.getItems()) {
            mergedQtyByVariant.merge(line.getVariantId(), line.getQuantity(), BigDecimal::add);
        }
        if (mergedQtyByVariant.isEmpty()) {
            throw new AppException(PurchasingErrorCode.PO_ITEMS_EMPTY);
        }

        Map<UUID, CatalogSkuSummaryDto> skuMap = catalogApi.getSkuSummaries(new ArrayList<>(mergedQtyByVariant.keySet()));
        String warehouseCode = (request.getWarehouseCode() != null && !request.getWarehouseCode().isBlank())
                ? request.getWarehouseCode().trim()
                : "WH_MAIN";

        if (request.getExpectedDate() != null && request.getExpectedDate().isBefore(today)) {
            throw new AppException(
                    com.aquasuite.ims.exception.CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Ngày dự kiến nhận không được trước ngày đặt hàng");
        }

        PurchaseOrder po = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode(poCodeGenerator.generatePoCode())
                .supplierId(supplier.getSupplierId())
                .supplierContractId(contract.getSupplierContractId())
                .paymentType(contract.getPaymentType())
                .paymentDays(contract.getPaymentDays())
                .paymentDueDate(contract.getPaymentDueDate())
                .warehouseCode(warehouseCode)
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(today)
                .expectedDate(request.getExpectedDate())
                .note(request.getNote() != null ? request.getNote().trim() : null)
                .createdBy(iamApi.getCurrentUserId())
                .build();

        List<ApplyContractResultResponse.AppliedContractItemInfo> applied = new ArrayList<>();
        List<ApplyContractResultResponse.SkippedContractItemInfo> skipped = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;
        int sortOrder = 0;

        for (Map.Entry<UUID, BigDecimal> entry : mergedQtyByVariant.entrySet()) {
            UUID variantId = entry.getKey();
            BigDecimal qty = entry.getValue();
            CatalogSkuSummaryDto skuDto = skuMap.get(variantId);
            if (skuDto == null) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_FOUND, variantId);
            }
            if (!"ACTIVE".equalsIgnoreCase(skuDto.status())) {
                throw new AppException(PurchasingErrorCode.SKU_NOT_ACTIVE, skuDto.sku());
            }
            String unit = (skuDto.unit() != null && !skuDto.unit().isBlank()) ? skuDto.unit() : "cái";
            if (!calculator.isValidQuantity(qty, unit)) {
                throw new AppException(PurchasingErrorCode.INVALID_QUANTITY, skuDto.sku());
            }

            ContractPriceResolver.ContractLineResolution resolution =
                    contractPriceResolver.resolveForVariant(contract, skuDto.variantId());
            if (resolution.match().isEmpty()) {
                skipped.add(ApplyContractResultResponse.SkippedContractItemInfo.builder()
                        .variantId(skuDto.variantId())
                        .sku(skuDto.sku())
                        .reason(resolution.skipReason())
                        .build());
                continue;
            }

            ContractPriceResolver.ResolvedContractMatch match = resolution.match().get();
            BigDecimal lineTotal = calculator.calculateLineTotal(qty, match.resolvedUnitCost());
            totalAmount = totalAmount.add(lineTotal);

            po.addItem(PurchaseOrderItem.builder()
                    .variantId(skuDto.variantId())
                    .sku(skuDto.sku())
                    .productName(skuDto.productName() != null ? skuDto.productName() : skuDto.variantName())
                    .unit(unit)
                    .quantityOrdered(qty)
                    .quantityReceived(BigDecimal.ZERO)
                    .unitCost(match.resolvedUnitCost())
                    .lineTotal(lineTotal)
                    .sourceContractItemId(match.sourceItem().getSupplierContractItemId())
                    .priceSource(PoPriceSource.CONTRACT)
                    .sortOrder(sortOrder++)
                    .build());

            applied.add(ApplyContractResultResponse.AppliedContractItemInfo.builder()
                    .variantId(skuDto.variantId())
                    .sku(skuDto.sku())
                    .sourceContractItemId(match.sourceItem().getSupplierContractItemId())
                    .resolvedUnitCost(match.resolvedUnitCost())
                    .build());
        }

        if (applied.isEmpty()) {
            String firstSku = skipped.isEmpty() ? "" : skipped.get(0).sku();
            throw new AppException(PurchasingErrorCode.PO_CONTRACT_SKU_NOT_ALLOWED, firstSku);
        }

        po.setTotalAmount(totalAmount);
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        List<String> warnings = computeContractWarnings(contract, saved, totalAmount);

        return ApplyContractResultResponse.builder()
                .purchaseOrder(mapToDetailResponse(saved, supplier, warnings))
                .appliedItems(applied)
                .skippedItems(skipped)
                .warnings(warnings)
                .build();
    }

    private void validateContractCapOnConfirm(
            SupplierContract contract,
            PurchaseOrder po,
            BigDecimal totalAmount) {
        Map<UUID, SupplierContractItem> contractItemByVariant = new HashMap<>();
        if (contract.getItems() != null) {
            for (SupplierContractItem ci : contract.getItems()) {
                contractItemByVariant.put(ci.getVariantId(), ci);
            }
        }

        Map<UUID, BigDecimal> poQtyByVariant = new LinkedHashMap<>();
        Map<UUID, String> skuByVariant = new HashMap<>();
        for (PurchaseOrderItem item : po.getItems()) {
            if (!contractItemByVariant.containsKey(item.getVariantId())) {
                throw new AppException(PurchasingErrorCode.PO_CONTRACT_SKU_NOT_ALLOWED, item.getSku());
            }
            poQtyByVariant.merge(item.getVariantId(), item.getQuantityOrdered(), BigDecimal::add);
            skuByVariant.putIfAbsent(item.getVariantId(), item.getSku());
        }

        ContractUsageQuery.ContractConsumptionSnapshot snap = contractUsageQuery.computeConsumption(contract);
        for (Map.Entry<UUID, BigDecimal> entry : poQtyByVariant.entrySet()) {
            UUID variantId = entry.getKey();
            BigDecimal requestedQty = entry.getValue();
            SupplierContractItem ci = contractItemByVariant.get(variantId);
            if (ci != null && ci.getContractQty() != null) {
                BigDecimal alreadyConsumed = snap.consumedQtyByVariant().getOrDefault(variantId, BigDecimal.ZERO);
                if (alreadyConsumed.add(requestedQty).compareTo(ci.getContractQty()) > 0) {
                    BigDecimal remaining = ci.getContractQty().subtract(alreadyConsumed).max(BigDecimal.ZERO);
                    throw new AppException(
                            PurchasingErrorCode.PO_CONTRACT_CAP_EXCEEDED,
                            String.format("SKU %s vượt số lượng hợp đồng (còn lại: %s)",
                                    skuByVariant.get(variantId),
                                    remaining.stripTrailingZeros().toPlainString()));
                }
            }
        }

        if (contract.getMaxTotalAmount() != null
                && totalAmount != null
                && snap.consumedAmount().add(totalAmount).compareTo(contract.getMaxTotalAmount()) > 0) {
            BigDecimal remainingAmt = contract.getMaxTotalAmount().subtract(snap.consumedAmount()).max(BigDecimal.ZERO);
            throw new AppException(
                    PurchasingErrorCode.PO_CONTRACT_CAP_EXCEEDED,
                    String.format("Tổng tiền đơn vượt hạn mức hợp đồng (còn lại: %s VND)",
                            remainingAmt.stripTrailingZeros().toPlainString()));
        }
    }

    private List<String> computeContractWarnings(
            SupplierContract contract,
            PurchaseOrder po,
            BigDecimal totalAmount) {
        if (contract == null || po == null || contractUsageQuery == null) {
            return Collections.emptyList();
        }
        List<String> warnings = new ArrayList<>();
        ContractUsageQuery.ContractConsumptionSnapshot snap = contractUsageQuery.computeConsumption(contract);

        Map<UUID, SupplierContractItem> contractItemByVariant = new HashMap<>();
        if (contract.getItems() != null) {
            for (SupplierContractItem ci : contract.getItems()) {
                contractItemByVariant.put(ci.getVariantId(), ci);
            }
        }

        if (po.getItems() != null) {
            Map<UUID, BigDecimal> draftQtyByVariant = new LinkedHashMap<>();
            Map<UUID, String> skuByVariant = new HashMap<>();
            for (PurchaseOrderItem item : po.getItems()) {
                draftQtyByVariant.merge(item.getVariantId(), item.getQuantityOrdered(), BigDecimal::add);
                skuByVariant.putIfAbsent(item.getVariantId(), item.getSku());
            }
            for (Map.Entry<UUID, BigDecimal> entry : draftQtyByVariant.entrySet()) {
                SupplierContractItem ci = contractItemByVariant.get(entry.getKey());
                if (ci != null && ci.getContractQty() != null) {
                    BigDecimal consumed = snap.consumedQtyByVariant().getOrDefault(entry.getKey(), BigDecimal.ZERO);
                    BigDecimal remaining = ci.getContractQty().subtract(consumed).max(BigDecimal.ZERO);
                    if (consumed.add(entry.getValue()).compareTo(ci.getContractQty()) > 0) {
                        warnings.add(String.format(
                                "Cảnh báo: SKU %s đang đặt %s vượt số lượng còn lại trên hợp đồng (%s)",
                                skuByVariant.get(entry.getKey()),
                                entry.getValue().stripTrailingZeros().toPlainString(),
                                remaining.stripTrailingZeros().toPlainString()));
                    }
                }
            }
        }

        if (contract.getMaxTotalAmount() != null
                && totalAmount != null
                && snap.consumedAmount().add(totalAmount).compareTo(contract.getMaxTotalAmount()) > 0) {
            BigDecimal remainingAmt = contract.getMaxTotalAmount().subtract(snap.consumedAmount()).max(BigDecimal.ZERO);
            warnings.add(String.format(
                    "Cảnh báo: Tổng tiền đơn (%s VND) vượt hạn mức giá trị còn lại của hợp đồng (%s VND)",
                    totalAmount.stripTrailingZeros().toPlainString(),
                    remainingAmt.stripTrailingZeros().toPlainString()));
        }
        return warnings;
    }

    @Override
    @Transactional
    public ApplyQuotationResultResponse applyQuotationToDraft(
            UUID purchaseOrderId,
            ApplyQuotationToPoRequest request) {
        if (supplierQuotationRepository == null) {
            throw new IllegalStateException("SupplierQuotationRepository is not configured");
        }
        PurchaseOrder po = purchaseOrderRepository.findById(purchaseOrderId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.PO_NOT_FOUND));
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new AppException(PurchasingErrorCode.PO_CANNOT_EDIT);
        }
        if (!Objects.equals(po.getVersion(), request.getVersion())) {
            throw new AppException(PurchasingErrorCode.PO_VERSION_CONFLICT);
        }
        if (po.getSupplierContractId() != null) {
            throw new AppException(PurchasingErrorCode.PO_CONTRACT_PRICE_LOCKED);
        }

        SupplierQuotation sq = supplierQuotationRepository.findById(request.getSupplierQuotationId())
                .orElseThrow(
                        () -> new AppException(PurchasingErrorCode.SQ_NOT_FOUND, request.getSupplierQuotationId()));
        quotationPriceResolver.assertQuotationUsableForPo(sq, LocalDate.now(purchasingClock));

        if (!Objects.equals(po.getSupplierId(), sq.getSupplierId())) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_SUPPLIER_MISMATCH);
        }
        if (po.getSupplierQuotationId() != null
                && !Objects.equals(po.getSupplierQuotationId(), sq.getSupplierQuotationId())) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_ALREADY_LINKED);
        }
        if (po.getSupplierQuotationId() == null
                && purchaseOrderRepository.existsBySupplierQuotationIdAndStatusNot(
                        sq.getSupplierQuotationId(), PurchaseOrderStatus.CANCELLED)) {
            throw new AppException(PurchasingErrorCode.PO_QUOTATION_ALREADY_LINKED);
        }

        List<ApplyQuotationResultResponse.AppliedQuotationItemInfo> applied = new ArrayList<>();
        List<ApplyQuotationResultResponse.SkippedQuotationItemInfo> skipped = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (PurchaseOrderItem item : po.getItems()) {
            QuotationPriceResolver.LineResolution res = quotationPriceResolver.resolveForVariant(
                    sq, item.getVariantId(), item.getQuantityOrdered());
            if (res.match().isPresent()) {
                QuotationPriceResolver.ResolvedMatch match = res.match().get();
                item.setUnitCost(match.resolvedUnitCost());
                BigDecimal lineTotal = calculator.calculateLineTotal(item.getQuantityOrdered(),
                        match.resolvedUnitCost());
                item.setLineTotal(lineTotal);
                item.setSourceQuotationItemId(match.sourceItem().getSupplierQuotationItemId());
                item.setPriceSource(PoPriceSource.QUOTATION);
                applied.add(ApplyQuotationResultResponse.AppliedQuotationItemInfo.builder()
                        .variantId(item.getVariantId())
                        .sku(item.getSku())
                        .sourceQuotationItemId(match.sourceItem().getSupplierQuotationItemId())
                        .resolvedUnitCost(match.resolvedUnitCost())
                        .appliedMinQty(match.sourceItem().getMinQty())
                        .build());
            } else {
                skipped.add(ApplyQuotationResultResponse.SkippedQuotationItemInfo.builder()
                        .variantId(item.getVariantId())
                        .sku(item.getSku())
                        .reason(res.skipReason())
                        .build());
            }
            if (item.getLineTotal() != null) {
                totalAmount = totalAmount.add(item.getLineTotal());
            }
        }

        if (!applied.isEmpty()) {
            po.setSupplierQuotationId(sq.getSupplierQuotationId());
        }
        po.setTotalAmount(totalAmount);
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        Supplier supplier = supplierRepository.findById(saved.getSupplierId()).orElse(null);

        return ApplyQuotationResultResponse.builder()
                .purchaseOrder(mapToDetailResponse(saved, supplier))
                .appliedItems(applied)
                .skippedItems(skipped)
                .build();
    }

    private List<CreatePoFromQuotationRequest.PoQuotationLineRequest> buildDefaultLinesFromQuotation(
            SupplierQuotation sq) {
        Map<UUID, BigDecimal> rfqQtyByItemId = new HashMap<>();
        if (sq.getRfqId() != null && quotationRequestRepository != null) {
            quotationRequestRepository.findById(sq.getRfqId()).ifPresent(rfq -> {
                for (QuotationRequestItem ri : rfq.getItems()) {
                    rfqQtyByItemId.put(ri.getRfqItemId(), ri.getQuantity());
                }
            });
        }

        Map<UUID, CreatePoFromQuotationRequest.PoQuotationLineRequest> byVariant = new java.util.LinkedHashMap<>();
        for (SupplierQuotationItem item : sq.getItems()) {
            if (item.getVariantId() == null || byVariant.containsKey(item.getVariantId())) {
                continue;
            }
            BigDecimal defaultQty = item.getRfqItemId() != null ? rfqQtyByItemId.get(item.getRfqItemId()) : null;
            if (defaultQty == null || defaultQty.compareTo(BigDecimal.ZERO) <= 0) {
                BigDecimal conv = item.getConversionFactor() != null ? item.getConversionFactor() : BigDecimal.ONE;
                BigDecimal minQ = item.getMinQty() != null ? item.getMinQty() : BigDecimal.ONE;
                defaultQty = minQ.multiply(conv);
            }
            byVariant.put(item.getVariantId(), CreatePoFromQuotationRequest.PoQuotationLineRequest.builder()
                    .variantId(item.getVariantId())
                    .quantity(defaultQty)
                    .build());
        }
        return new ArrayList<>(byVariant.values());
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

            // Low stock condition: minimumQty > 0 and availableQty <= minimumQty (BR-07 parity with UC-31)
            if (minimumQty.compareTo(BigDecimal.ZERO) > 0 && availableQty.compareTo(minimumQty) <= 0) {
                BigDecimal incoming = incomingMap.getOrDefault(sku.variantId(), BigDecimal.ZERO);
                BigDecimal proposedQty = computeSuggestedOrderQty(availableQty, minimumQty, maximumQty, incoming);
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

    private BigDecimal computeSuggestedOrderQty(
            BigDecimal availableQty,
            BigDecimal minimumQty,
            BigDecimal maximumQty,
            BigDecimal incoming) {
        if (maximumQty != null && maximumQty.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal proposedQty = maximumQty.subtract(availableQty).subtract(incoming);
            return proposedQty.compareTo(BigDecimal.ZERO) > 0 ? proposedQty : null;
        }
        // When maximumQty is not configured, target bringing projected stock above minimumQty
        if (availableQty.add(incoming).compareTo(minimumQty) > 0) {
            return null;
        }
        BigDecimal deficit = minimumQty.subtract(availableQty).subtract(incoming);
        return deficit.compareTo(BigDecimal.ZERO) > 0 ? deficit : BigDecimal.ONE;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierItemOptionResponse> getSupplierItems(UUID supplierId, boolean all) {
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new AppException(PurchasingErrorCode.SUPPLIER_NOT_FOUND, supplierId));

        List<SupplierProduct> supplierProducts = supplierProductRepository.findByIdSupplierId(supplierId);
        Map<UUID, BigDecimal> lastPriceMap = supplierProducts.stream()
                .filter(sp -> sp.getLastSupplyPrice() != null)
                .collect(Collectors.toMap(sp -> sp.getId().getProductId(), SupplierProduct::getLastSupplyPrice, (a, b) -> a));

        Set<UUID> suppliedProductIds = supplierProducts.stream()
                .map(sp -> sp.getId().getProductId())
                .collect(Collectors.toSet());

        if (!all) {
            if (suppliedProductIds.isEmpty()) {
                return Collections.emptyList();
            }
            List<CatalogSkuSummaryDto> skus = catalogApi.getSkusByProductIds(suppliedProductIds);
            return skus.stream()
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
        return mapToDetailResponse(po, supplier, Collections.emptyList());
    }

    private PurchaseOrderResponse mapToDetailResponse(
            PurchaseOrder po,
            Supplier supplier,
            List<String> warnings) {
        List<UUID> variantIds = po.getItems() != null
                ? po.getItems().stream().map(PurchaseOrderItem::getVariantId).toList()
                : Collections.emptyList();
        Map<UUID, CatalogSkuSummaryDto> skuMap = variantIds.isEmpty()
                ? Collections.emptyMap()
                : catalogApi.getSkuSummaries(variantIds);

        List<SupplierProduct> supplierProducts = supplierProductRepository.findByIdSupplierId(po.getSupplierId());
        Map<UUID, BigDecimal> lastPriceMap = supplierProducts.stream()
                .filter(sp -> sp.getLastSupplyPrice() != null)
                .collect(Collectors.toMap(
                        sp -> sp.getId().getProductId(),
                        SupplierProduct::getLastSupplyPrice,
                        (a, b) -> a));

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
                        .lastSupplyPrice(productId != null ? lastPriceMap.get(productId) : null)
                        .sourceQuotationItemId(item.getSourceQuotationItemId())
                        .sourceContractItemId(item.getSourceContractItemId())
                        .priceSource(item.getPriceSource())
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
                        .paymentDueDate(gr.paymentDueDate())
                        .supplierInvoiceNo(gr.supplierInvoiceNo())
                        .totalAmount(gr.totalAmount())
                        .confirmedAt(gr.confirmedAt())
                        .build());
            }
        }

        String quotationCode = (po.getSupplierQuotationId() != null && supplierQuotationRepository != null)
                ? supplierQuotationRepository.findById(po.getSupplierQuotationId())
                        .map(SupplierQuotation::getQuotationCode)
                        .orElse(null)
                : null;

        String contractCode = (po.getSupplierContractId() != null && supplierContractRepository != null)
                ? supplierContractRepository.findById(po.getSupplierContractId())
                        .map(SupplierContract::getContractCode)
                        .orElse(null)
                : null;

        return PurchaseOrderResponse.builder()
                .purchaseOrderId(po.getPurchaseOrderId())
                .poCode(po.getPoCode())
                .supplierId(po.getSupplierId())
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierPhone(supplier != null ? supplier.getPhone() : null)
                .supplierQuotationId(po.getSupplierQuotationId())
                .supplierQuotationCode(quotationCode)
                .supplierContractId(po.getSupplierContractId())
                .supplierContractCode(contractCode)
                .paymentType(po.getPaymentType())
                .paymentDays(po.getPaymentDays())
                .paymentDueDate(po.getPaymentDueDate())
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
                .warnings(warnings != null && !warnings.isEmpty() ? warnings : null)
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
                items,
                po.getPaymentType(),
                po.getPaymentDays(),
                po.getPaymentDueDate()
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
