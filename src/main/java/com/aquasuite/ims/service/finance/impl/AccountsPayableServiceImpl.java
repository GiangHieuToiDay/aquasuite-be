package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.finance.request.ApproveSupplierDiscrepancyRequest;
import com.aquasuite.ims.dto.finance.request.CreateSupplierInvoiceRequest;
import com.aquasuite.ims.dto.finance.request.ProposeSupplierPaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.ProposedInvoicePaymentLineRequest;
import com.aquasuite.ims.dto.finance.request.SupplierInvoiceItemRequest;
import com.aquasuite.ims.dto.finance.request.UpdateSupplierFinanceProfileRequest;
import com.aquasuite.ims.dto.finance.response.GrnCandidateSummaryResponse;
import com.aquasuite.ims.dto.finance.response.PoItemMatchingCandidateResponse;
import com.aquasuite.ims.dto.finance.response.PoMatchingCandidateResponse;
import com.aquasuite.ims.dto.finance.response.ProposedPaymentVoucherResponse;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.dto.finance.response.SupplierFinanceProfileResponse;
import com.aquasuite.ims.dto.finance.response.SupplierInvoiceDetailResponse;
import com.aquasuite.ims.dto.finance.response.SupplierInvoiceLineMatchResponse;
import com.aquasuite.ims.dto.finance.response.SupplierInvoiceListItemResponse;
import com.aquasuite.ims.dto.finance.response.SupplierPayableSummaryResponse;
import com.aquasuite.ims.dto.finance.response.SupplierPaymentHistoryItemResponse;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierFinanceProfile;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.SupplierInvoiceGrnLink;
import com.aquasuite.ims.entity.finance.SupplierInvoiceItem;
import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.entity.inventory.GoodsReceipt;
import com.aquasuite.ims.entity.inventory.GoodsReceiptItem;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.LineMatchStatus;
import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.finance.AccountsPayableErrorCode;
import com.aquasuite.ims.exception.finance.PaymentVoucherErrorCode;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.repository.finance.CashAccountRepository;
import com.aquasuite.ims.repository.finance.PaymentVoucherRepository;
import com.aquasuite.ims.repository.finance.SupplierFinanceProfileRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceGrnLinkRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceItemRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceRepository;
import com.aquasuite.ims.repository.finance.SupplierPaymentAllocationRepository;
import com.aquasuite.ims.repository.inventory.GoodsReceiptItemRepository;
import com.aquasuite.ims.repository.inventory.GoodsReceiptRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderItemRepository;
import com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository;
import com.aquasuite.ims.service.finance.AccountsPayableService;
import com.aquasuite.ims.service.finance.SupplierReconciliationPdfService;
import com.aquasuite.ims.util.PageableUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AccountsPayableServiceImpl implements AccountsPayableService {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter CODE_MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyyMM");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal OWNER_APPROVAL_THRESHOLD = new BigDecimal("20000000.00");
    private static final int DEFAULT_PAYMENT_TERM_DAYS = 30;
    private static final int DUE_SOON_DAYS = 7;
    private static final String GRN_STATUS_CONFIRMED = "CONFIRMED";
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final List<PurchaseOrderStatus> ELIGIBLE_PO_STATUSES = List.of(
            PurchaseOrderStatus.CONFIRMED,
            PurchaseOrderStatus.PARTIALLY_RECEIVED,
            PurchaseOrderStatus.COMPLETED);

    private static final Set<PaymentVoucherStatus> PENDING_DISBURSEMENT_STATUSES = EnumSet.of(
            PaymentVoucherStatus.DRAFT,
            PaymentVoucherStatus.PENDING_APPROVAL,
            PaymentVoucherStatus.APPROVED);

    private static final Set<String> ALLOWED_INVOICE_SORT_FIELDS = Set.of(
            "invoiceDate",
            "dueDate",
            "totalAmount",
            "paidAmount",
            "systemInvoiceCode",
            "supplierInvoiceNo",
            "matchingStatus",
            "paymentStatus",
            "createdAt");

    private final SupplierRepository supplierRepository;
    private final SupplierFinanceProfileRepository supplierFinanceProfileRepository;
    private final SupplierInvoiceRepository supplierInvoiceRepository;
    private final SupplierInvoiceGrnLinkRepository supplierInvoiceGrnLinkRepository;
    private final SupplierInvoiceItemRepository supplierInvoiceItemRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderItemRepository purchaseOrderItemRepository;
    private final GoodsReceiptRepository goodsReceiptRepository;
    private final GoodsReceiptItemRepository goodsReceiptItemRepository;
    private final ProductVariantRepository productVariantRepository;
    private final CashAccountRepository cashAccountRepository;
    private final PaymentVoucherRepository paymentVoucherRepository;
    private final SupplierPaymentAllocationRepository supplierPaymentAllocationRepository;
    private final SupplierReconciliationPdfService supplierReconciliationPdfService;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<SupplierPayableSummaryResponse> listSuppliers(
            String keyword,
            boolean hasDebtOnly,
            int page,
            int size,
            String sortBy,
            String direction) {
        LocalDate today = LocalDate.now(VIETNAM_ZONE);
        LocalDate dueSoonCutoff = today.plusDays(DUE_SOON_DAYS);

        List<Supplier> suppliers = supplierRepository.findAll();
        Map<UUID, SupplierFinanceProfile> profileBySupplierId = supplierFinanceProfileRepository.findAll()
                .stream()
                .collect(Collectors.toMap(
                        SupplierFinanceProfile::getSupplierId,
                        Function.identity(),
                        (a, b) -> a));

        Map<UUID, List<SupplierInvoice>> invoicesBySupplier = supplierInvoiceRepository
                .findByStatus(SupplierInvoiceStatus.CONFIRMED)
                .stream()
                .collect(Collectors.groupingBy(SupplierInvoice::getSupplierId));

        String normalizedKeyword = normalizeKeyword(keyword);

        List<SupplierPayableSummaryResponse> summaries = suppliers.stream()
                .filter(supplier -> matchesSupplierKeyword(supplier, normalizedKeyword))
                .map(supplier -> toSupplierSummary(
                        supplier,
                        profileBySupplierId.get(supplier.getSupplierId()),
                        invoicesBySupplier.getOrDefault(supplier.getSupplierId(), List.of()),
                        today,
                        dueSoonCutoff))
                .filter(summary -> !hasDebtOnly || summary.totalRemaining().compareTo(BigDecimal.ZERO) > 0)
                .sorted(supplierSummaryComparator(sortBy, direction))
                .toList();

        int safePage = PageableUtils.sanitizePage(page);
        int safeSize = PageableUtils.sanitizeSize(size);
        int fromIndex = Math.min(safePage * safeSize, summaries.size());
        int toIndex = Math.min(fromIndex + safeSize, summaries.size());
        int totalPages = summaries.isEmpty() ? 0 : (int) Math.ceil((double) summaries.size() / safeSize);

        return PageResponse.of(
                summaries.subList(fromIndex, toIndex),
                safePage,
                safeSize,
                summaries.size(),
                totalPages);
    }

    @Override
    @Transactional
    public SupplierFinanceProfileResponse updateSupplierFinanceProfile(
            UUID supplierId,
            UpdateSupplierFinanceProfileRequest request,
            UUID actorId) {
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_NOT_FOUND));

        if (request.defaultPaymentTermDays() != null && request.defaultPaymentTermDays() < 0) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Kỳ hạn thanh toán mặc định không được âm");
        }
        if (request.creditLimit() != null && request.creditLimit().compareTo(BigDecimal.ZERO) < 0) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Hạn mức công nợ không được âm");
        }

        SupplierFinanceProfile profile = supplierFinanceProfileRepository.findById(supplierId)
                .orElseGet(() -> SupplierFinanceProfile.builder()
                        .supplierId(supplierId)
                        .defaultPaymentTermDays(DEFAULT_PAYMENT_TERM_DAYS)
                        .creditLimit(BigDecimal.ZERO)
                        .build());

        profile.setBankName(trimToNull(request.bankName()));
        profile.setBankBranch(trimToNull(request.bankBranch()));
        profile.setBankAccountNo(trimToNull(request.bankAccountNo()));
        profile.setBankAccountHolder(trimToNull(request.bankAccountHolder()));
        if (request.defaultPaymentTermDays() != null) {
            profile.setDefaultPaymentTermDays(request.defaultPaymentTermDays());
        } else if (profile.getDefaultPaymentTermDays() == null) {
            profile.setDefaultPaymentTermDays(DEFAULT_PAYMENT_TERM_DAYS);
        }
        if (request.creditLimit() != null) {
            profile.setCreditLimit(request.creditLimit().setScale(2, RoundingMode.HALF_UP));
        } else if (profile.getCreditLimit() == null) {
            profile.setCreditLimit(BigDecimal.ZERO);
        }
        profile.setNote(trimToNull(request.note()));
        profile.setUpdatedBy(actorId);

        SupplierFinanceProfile saved = supplierFinanceProfileRepository.save(profile);
        return SupplierFinanceProfileResponse.builder()
                .supplierId(saved.getSupplierId())
                .supplierCode(supplier.getSupplierCode())
                .supplierName(supplier.getSupplierName())
                .bankName(saved.getBankName())
                .bankBranch(saved.getBankBranch())
                .bankAccountNo(saved.getBankAccountNo())
                .bankAccountHolder(saved.getBankAccountHolder())
                .defaultPaymentTermDays(saved.getDefaultPaymentTermDays())
                .creditLimit(saved.getCreditLimit())
                .note(saved.getNote())
                .updatedBy(saved.getUpdatedBy())
                .updatedAt(saved.getUpdatedAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public StatementDocument exportReconciliationMinutesPdf(UUID supplierId, LocalDate from, LocalDate to) {
        PageableUtils.validateDateRange(from, to);

        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_NOT_FOUND));
        SupplierFinanceProfile profile = supplierFinanceProfileRepository.findById(supplierId).orElse(null);

        List<SupplierInvoice> confirmedInvoices = supplierInvoiceRepository
                .findBySupplierIdAndStatusOrderByInvoiceDateAsc(supplierId, SupplierInvoiceStatus.CONFIRMED);

        List<PaymentVoucher> paidVouchers = supplierId == null
                ? List.of()
                : paymentVoucherRepository
                        .findBySupplierIdAndStatusOrderByVoucherDateAscCreatedAtAsc(supplierId, PaymentVoucherStatus.PAID)
                        .stream()
                        .filter(v -> v.getVoucherCategory() == PaymentVoucherCategory.SUPPLIER_PAYMENT)
                        .toList();

        List<UUID> paidVoucherIds = paidVouchers.stream().map(PaymentVoucher::getVoucherId).toList();
        Map<UUID, List<SupplierPaymentAllocation>> allocationsByVoucher = paidVoucherIds.isEmpty()
                ? Map.of()
                : supplierPaymentAllocationRepository
                        .findByVoucherIdInAndStatus(paidVoucherIds, SupplierAllocationStatus.ACTIVE)
                        .stream()
                        .collect(Collectors.groupingBy(SupplierPaymentAllocation::getVoucherId));

        return supplierReconciliationPdfService.generate(
                supplier,
                profile,
                confirmedInvoices,
                paidVouchers,
                allocationsByVoucher,
                from,
                to);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<SupplierInvoiceListItemResponse> listSupplierInvoices(
            UUID supplierId,
            ThreeWayMatchStatus matchingStatus,
            SupplierInvoicePaymentStatus paymentStatus,
            boolean overdueOnly,
            String keyword,
            int page,
            int size,
            String sortBy,
            String direction) {
        LocalDate today = LocalDate.now(VIETNAM_ZONE);
        String normalizedKeyword = normalizeKeyword(keyword);

        Set<UUID> keywordSupplierIds = normalizedKeyword == null
                ? Set.of()
                : supplierRepository.findAll().stream()
                        .filter(s -> matchesSupplierKeyword(s, normalizedKeyword))
                        .map(Supplier::getSupplierId)
                        .collect(Collectors.toSet());

        Specification<SupplierInvoice> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (supplierId != null) {
                predicates.add(cb.equal(root.get("supplierId"), supplierId));
            }
            if (matchingStatus != null) {
                predicates.add(cb.equal(root.get("matchingStatus"), matchingStatus));
            }
            if (paymentStatus != null) {
                predicates.add(cb.equal(root.get("paymentStatus"), paymentStatus));
            }
            if (overdueOnly) {
                predicates.add(cb.equal(root.get("status"), SupplierInvoiceStatus.CONFIRMED));
                predicates.add(cb.notEqual(root.get("paymentStatus"), SupplierInvoicePaymentStatus.PAID));
                predicates.add(cb.lessThan(root.get("dueDate"), today));
            }
            if (normalizedKeyword != null) {
                String pattern = "%" + normalizedKeyword + "%";
                List<Predicate> kwPredicates = new ArrayList<>();
                kwPredicates.add(cb.like(cb.lower(root.get("systemInvoiceCode")), pattern));
                kwPredicates.add(cb.like(cb.lower(root.get("supplierInvoiceNo")), pattern));
                kwPredicates.add(cb.like(cb.lower(cb.coalesce(root.get("invoiceSymbol"), "")), pattern));
                if (!keywordSupplierIds.isEmpty()) {
                    kwPredicates.add(root.get("supplierId").in(keywordSupplierIds));
                }
                predicates.add(cb.or(kwPredicates.toArray(Predicate[]::new)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Pageable pageable = PageableUtils.createPageable(
                page,
                size,
                sortBy,
                direction,
                ALLOWED_INVOICE_SORT_FIELDS,
                "invoiceDate",
                Sort.Direction.DESC);

        Page<SupplierInvoice> invoicePage = supplierInvoiceRepository.findAll(spec, pageable);
        List<SupplierInvoice> content = invoicePage.getContent();

        Set<UUID> supplierIds = content.stream().map(SupplierInvoice::getSupplierId).collect(Collectors.toSet());
        Set<UUID> poIds = content.stream()
                .map(SupplierInvoice::getPurchaseOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<UUID, Supplier> supplierMap = supplierIds.isEmpty()
                ? Map.of()
                : supplierRepository.findAllById(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity(), (a, b) -> a));

        Map<UUID, PurchaseOrder> poMap = poIds.isEmpty()
                ? Map.of()
                : purchaseOrderRepository.findAllById(poIds).stream()
                        .collect(Collectors.toMap(PurchaseOrder::getPurchaseOrderId, Function.identity(), (a, b) -> a));

        return PageResponse.from(invoicePage, inv -> toListItemResponse(
                inv,
                supplierMap.get(inv.getSupplierId()),
                inv.getPurchaseOrderId() != null ? poMap.get(inv.getPurchaseOrderId()) : null,
                today));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PoMatchingCandidateResponse> getPoCandidates(UUID supplierId) {
        List<PurchaseOrder> orders;
        if (supplierId != null) {
            supplierRepository.findById(supplierId)
                    .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_NOT_FOUND));
            orders = purchaseOrderRepository.findBySupplierIdAndStatusIn(supplierId, ELIGIBLE_PO_STATUSES);
        } else {
            orders = purchaseOrderRepository.findAll().stream()
                    .filter(po -> ELIGIBLE_PO_STATUSES.contains(po.getStatus()))
                    .toList();
        }

        if (orders.isEmpty()) {
            return List.of();
        }

        List<PurchaseOrder> sortedOrders = orders.stream()
                .sorted(Comparator.comparing(PurchaseOrder::getOrderDate, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(PurchaseOrder::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        Set<UUID> supplierIds = sortedOrders.stream().map(PurchaseOrder::getSupplierId).collect(Collectors.toSet());
        Map<UUID, Supplier> supplierMap = supplierRepository.findAllById(supplierIds).stream()
                .collect(Collectors.toMap(Supplier::getSupplierId, Function.identity(), (a, b) -> a));

        List<UUID> poIds = sortedOrders.stream().map(PurchaseOrder::getPurchaseOrderId).toList();
        List<GoodsReceipt> allGrns = goodsReceiptRepository.findByPurchaseOrderIdInOrderByCreatedAtDesc(poIds);
        Map<UUID, List<GoodsReceipt>> confirmedGrnsByPo = allGrns.stream()
                .filter(grn -> GRN_STATUS_CONFIRMED.equalsIgnoreCase(grn.getStatus()))
                .collect(Collectors.groupingBy(GoodsReceipt::getPurchaseOrderId));

        List<UUID> confirmedGrnIds = confirmedGrnsByPo.values().stream()
                .flatMap(Collection::stream)
                .map(GoodsReceipt::getGoodsReceiptId)
                .toList();

        Set<UUID> linkedActiveGrnIds = resolveActiveLinkedGrnIds(confirmedGrnIds);

        List<PoMatchingCandidateResponse> result = new ArrayList<>(sortedOrders.size());
        for (PurchaseOrder po : sortedOrders) {
            Supplier supplier = supplierMap.get(po.getSupplierId());
            List<GoodsReceipt> poConfirmedGrns = confirmedGrnsByPo.getOrDefault(po.getPurchaseOrderId(), List.of());
            Map<UUID, BigDecimal> confirmedGrnQtyByVariant = aggregateGrnQtyByVariant(poConfirmedGrns);
            Map<UUID, BigDecimal> priorInvoicedByVariant = aggregateConfirmedInvoicedQtyByVariant(po.getPurchaseOrderId(), null);

            List<PurchaseOrderItem> poItems = purchaseOrderItemRepository
                    .findByPurchaseOrderPurchaseOrderId(po.getPurchaseOrderId());

            List<GrnCandidateSummaryResponse> grnSummaries = poConfirmedGrns.stream()
                    .map(grn -> GrnCandidateSummaryResponse.builder()
                            .goodsReceiptId(grn.getGoodsReceiptId())
                            .receiptCode(grn.getReceiptCode())
                            .receiptDate(grn.getReceiptDate())
                            .status(grn.getStatus())
                            .totalAmount(nvl(grn.getTotalAmount()))
                            .supplierInvoiceNo(grn.getSupplierInvoiceNo())
                            .alreadyLinkedToInvoice(linkedActiveGrnIds.contains(grn.getGoodsReceiptId()))
                            .build())
                    .toList();

            List<PoItemMatchingCandidateResponse> itemCandidates = poItems.stream()
                    .map(item -> {
                        BigDecimal received = confirmedGrnQtyByVariant.getOrDefault(item.getVariantId(), BigDecimal.ZERO);
                        BigDecimal alreadyInvoiced = priorInvoicedByVariant.getOrDefault(item.getVariantId(), BigDecimal.ZERO);
                        BigDecimal remainingToInvoice = received.subtract(alreadyInvoiced).max(BigDecimal.ZERO);
                        return PoItemMatchingCandidateResponse.builder()
                                .purchaseOrderItemId(item.getPurchaseOrderItemId())
                                .variantId(item.getVariantId())
                                .sku(item.getSku())
                                .productName(item.getProductName())
                                .unit(item.getUnit())
                                .quantityOrdered(nvl(item.getQuantityOrdered()))
                                .quantityReceived(received)
                                .quantityAlreadyInvoiced(alreadyInvoiced)
                                .remainingToInvoiceQty(remainingToInvoice)
                                .unitCost(nvl(item.getUnitCost()))
                                .build();
                    })
                    .toList();

            result.add(PoMatchingCandidateResponse.builder()
                    .purchaseOrderId(po.getPurchaseOrderId())
                    .poCode(po.getPoCode())
                    .supplierId(po.getSupplierId())
                    .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                    .supplierName(supplier != null ? supplier.getSupplierName() : null)
                    .status(po.getStatus())
                    .orderDate(po.getOrderDate())
                    .expectedDate(po.getExpectedDate())
                    .totalAmount(nvl(po.getTotalAmount()))
                    .confirmedGrns(grnSummaries)
                    .items(itemCandidates)
                    .build());
        }
        return result;
    }

    @Override
    @Transactional
    public SupplierInvoiceDetailResponse createSupplierInvoice(
            CreateSupplierInvoiceRequest request,
            UUID actorId) {
        Supplier supplier = supplierRepository.findById(request.supplierId())
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_NOT_FOUND));

        if (request.items() == null || request.items().isEmpty()) {
            throw new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_ITEMS_EMPTY);
        }

        String invoiceNo = request.supplierInvoiceNo().trim();
        String invoiceSymbol = trimToNull(request.invoiceSymbol());

        if (supplierInvoiceRepository.existsActiveDuplicate(request.supplierId(), invoiceNo, invoiceSymbol)) {
            throw new AppException(AccountsPayableErrorCode.DUPLICATE_SUPPLIER_INVOICE);
        }

        SupplierFinanceProfile profile = supplierFinanceProfileRepository.findById(request.supplierId()).orElse(null);
        int defaultTermDays = profile != null && profile.getDefaultPaymentTermDays() != null
                ? profile.getDefaultPaymentTermDays()
                : DEFAULT_PAYMENT_TERM_DAYS;

        LocalDate invoiceDate = request.invoiceDate();
        LocalDate dueDate = request.dueDate() != null ? request.dueDate() : invoiceDate.plusDays(defaultTermDays);
        if (dueDate.isBefore(invoiceDate)) {
            throw new AppException(AccountsPayableErrorCode.INVALID_DUE_DATE);
        }

        PurchaseOrder po = null;
        List<GoodsReceipt> linkedGrns = List.of();
        if (request.purchaseOrderId() != null) {
            po = purchaseOrderRepository.findById(request.purchaseOrderId())
                    .orElseThrow(() -> new AppException(AccountsPayableErrorCode.PURCHASE_ORDER_NOT_FOUND));
            if (!request.supplierId().equals(po.getSupplierId())) {
                throw new AppException(AccountsPayableErrorCode.PURCHASE_ORDER_SUPPLIER_MISMATCH);
            }
            linkedGrns = resolveAndValidatePoGrns(po.getPurchaseOrderId(), request.goodsReceiptIds());
        } else if (request.goodsReceiptIds() != null && !request.goodsReceiptIds().isEmpty()) {
            throw new AppException(AccountsPayableErrorCode.PURCHASE_ORDER_NOT_FOUND);
        }

        Set<UUID> variantIds = request.items().stream()
                .map(SupplierInvoiceItemRequest::variantId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, ProductVariant> variantMap = productVariantRepository.findAllById(variantIds).stream()
                .collect(Collectors.toMap(ProductVariant::getVariantId, Function.identity(), (a, b) -> a));

        for (UUID variantId : variantIds) {
            if (!variantMap.containsKey(variantId)) {
                throw new AppException(
                        CommonErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy biến thể sản phẩm: " + variantId);
            }
        }

        BigDecimal headerDiscount = scaleMoney(nvl(request.discountAmount()));
        BigDecimal landedCost = scaleMoney(nvl(request.landedCostAmount()));
        if (headerDiscount.compareTo(BigDecimal.ZERO) < 0 || landedCost.compareTo(BigDecimal.ZERO) < 0) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Chiết khấu và chi phí mua hàng không được âm");
        }

        List<LineCalculation> lineCalculations = new ArrayList<>(request.items().size());
        BigDecimal goodsSubtotal = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;

        for (SupplierInvoiceItemRequest itemReq : request.items()) {
            BigDecimal qty = itemReq.invoicedQty().setScale(2, RoundingMode.HALF_UP);
            BigDecimal unitCost = scaleMoney(itemReq.invoicedUnitCost());
            if (qty.compareTo(BigDecimal.ZERO) <= 0 || unitCost.compareTo(BigDecimal.ZERO) < 0) {
                throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Số lượng và đơn giá hóa đơn không hợp lệ");
            }

            BigDecimal lineGross = scaleMoney(qty.multiply(unitCost));
            BigDecimal lineDiscount = scaleMoney(nvl(itemReq.discountAmount()));
            if (lineDiscount.compareTo(BigDecimal.ZERO) < 0 || lineDiscount.compareTo(lineGross) > 0) {
                throw new AppException(
                        CommonErrorCode.INVALID_REQUEST_PARAM,
                        "Chiết khấu dòng hàng không hợp lệ");
            }

            BigDecimal lineNet = lineGross.subtract(lineDiscount);
            BigDecimal vatRate = nvl(itemReq.vatRate()).setScale(2, RoundingMode.HALF_UP);
            if (vatRate.compareTo(BigDecimal.ZERO) < 0) {
                throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM, "Thuế suất VAT không được âm");
            }

            BigDecimal lineVat = scaleMoney(lineNet.multiply(vatRate).divide(HUNDRED, 2, RoundingMode.HALF_UP));

            goodsSubtotal = goodsSubtotal.add(lineNet);
            totalVat = totalVat.add(lineVat);
            lineCalculations.add(new LineCalculation(itemReq, qty, unitCost, lineDiscount, lineNet, vatRate, lineVat));
        }

        if (headerDiscount.compareTo(goodsSubtotal) > 0) {
            throw new AppException(
                    CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Chiết khấu hóa đơn không được vượt quá tổng tiền hàng");
        }

        List<BigDecimal> allocatedLandedCosts = allocateLandedCosts(lineCalculations, goodsSubtotal, landedCost);

        BigDecimal totalAmount = goodsSubtotal
                .subtract(headerDiscount)
                .add(totalVat)
                .add(landedCost)
                .max(BigDecimal.ZERO);

        UUID invoiceId = UUID.randomUUID();
        SupplierInvoice invoice = SupplierInvoice.builder()
                .supplierInvoiceId(invoiceId)
                .systemInvoiceCode(generateSystemInvoiceCode(invoiceDate))
                .supplierId(supplier.getSupplierId())
                .purchaseOrderId(po != null ? po.getPurchaseOrderId() : null)
                .supplierInvoiceNo(invoiceNo)
                .invoiceSymbol(invoiceSymbol)
                .invoiceDate(invoiceDate)
                .dueDate(dueDate)
                .goodsSubtotal(goodsSubtotal)
                .discountAmount(headerDiscount)
                .vatAmount(totalVat)
                .landedCostAmount(landedCost)
                .totalAmount(totalAmount)
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.PENDING_REVIEW)
                .discrepancyApproved(false)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .attachmentUrl(trimToNull(request.attachmentUrl()))
                .note(trimToNull(request.note()))
                .createdBy(actorId)
                .build();

        List<SupplierInvoiceItem> invoiceItems = new ArrayList<>(lineCalculations.size());
        for (int i = 0; i < lineCalculations.size(); i++) {
            LineCalculation calc = lineCalculations.get(i);
            ProductVariant variant = variantMap.get(calc.request().variantId());
            BigDecimal allocLanded = allocatedLandedCosts.get(i);
            BigDecimal lineTotal = calc.lineNet().add(calc.lineVat()).add(allocLanded);

            invoiceItems.add(SupplierInvoiceItem.builder()
                    .supplierInvoiceItemId(UUID.randomUUID())
                    .supplierInvoiceId(invoiceId)
                    .purchaseOrderItemId(calc.request().purchaseOrderItemId())
                    .variantId(variant.getVariantId())
                    .sku(variant.getSku())
                    .itemName(variant.getVariantName())
                    .unit(variant.getUnit())
                    .invoicedQty(calc.qty())
                    .invoicedUnitCost(calc.unitCost())
                    .discountAmount(calc.lineDiscount())
                    .vatRate(calc.vatRate())
                    .vatAmount(calc.lineVat())
                    .allocatedLandedCost(allocLanded)
                    .lineTotal(lineTotal)
                    .build());
        }

        evaluateThreeWayMatching(invoice, invoiceItems, po, linkedGrns);

        SupplierInvoice savedInvoice = supplierInvoiceRepository.save(invoice);
        List<SupplierInvoiceItem> savedItems = supplierInvoiceItemRepository.saveAll(invoiceItems);

        if (!linkedGrns.isEmpty()) {
            List<SupplierInvoiceGrnLink> links = linkedGrns.stream()
                    .map(grn -> SupplierInvoiceGrnLink.builder()
                            .linkId(UUID.randomUUID())
                            .supplierInvoiceId(savedInvoice.getSupplierInvoiceId())
                            .goodsReceiptId(grn.getGoodsReceiptId())
                            .build())
                    .toList();
            supplierInvoiceGrnLinkRepository.saveAll(links);
        }

        return assembleInvoiceDetail(savedInvoice, supplier, po, linkedGrns, savedItems, List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierInvoiceDetailResponse getSupplierInvoiceDetail(UUID supplierInvoiceId) {
        SupplierInvoice invoice = supplierInvoiceRepository.findById(supplierInvoiceId)
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_NOT_FOUND));

        Supplier supplier = supplierRepository.findById(invoice.getSupplierId()).orElse(null);
        PurchaseOrder po = invoice.getPurchaseOrderId() != null
                ? purchaseOrderRepository.findById(invoice.getPurchaseOrderId()).orElse(null)
                : null;

        List<SupplierInvoiceGrnLink> links = supplierInvoiceGrnLinkRepository.findBySupplierInvoiceId(supplierInvoiceId);
        List<UUID> grnIds = links.stream().map(SupplierInvoiceGrnLink::getGoodsReceiptId).toList();
        List<GoodsReceipt> grns = grnIds.isEmpty() ? List.of() : goodsReceiptRepository.findAllById(grnIds);

        List<SupplierInvoiceItem> items = supplierInvoiceItemRepository.findBySupplierInvoiceId(supplierInvoiceId);
        List<SupplierPaymentHistoryItemResponse> paymentHistory = loadPaymentHistory(supplierInvoiceId);

        return assembleInvoiceDetail(invoice, supplier, po, grns, items, paymentHistory);
    }

    @Override
    @Transactional
    public SupplierInvoiceDetailResponse reEvaluateMatching(UUID supplierInvoiceId, UUID actorId) {
        SupplierInvoice invoice = supplierInvoiceRepository.findByIdForUpdate(supplierInvoiceId)
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_NOT_FOUND));

        if (invoice.getStatus() == SupplierInvoiceStatus.VOIDED) {
            throw new AppException(AccountsPayableErrorCode.INVOICE_ALREADY_PAID_OR_VOIDED);
        }

        Supplier supplier = supplierRepository.findById(invoice.getSupplierId()).orElse(null);
        List<SupplierInvoiceItem> items = supplierInvoiceItemRepository.findBySupplierInvoiceId(supplierInvoiceId);
        List<SupplierInvoiceGrnLink> existingLinks = supplierInvoiceGrnLinkRepository.findBySupplierInvoiceId(supplierInvoiceId);

        if (invoice.getPurchaseOrderId() == null) {
            evaluateThreeWayMatching(invoice, items, null, List.of());
            SupplierInvoice saved = supplierInvoiceRepository.save(invoice);
            List<SupplierInvoiceItem> savedItems = supplierInvoiceItemRepository.saveAll(items);
            return assembleInvoiceDetail(saved, supplier, null, List.of(), savedItems, loadPaymentHistory(supplierInvoiceId));
        }

        PurchaseOrder po = purchaseOrderRepository.findById(invoice.getPurchaseOrderId())
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.PURCHASE_ORDER_NOT_FOUND));

        List<GoodsReceipt> allConfirmedGrns = goodsReceiptRepository
                .findByPurchaseOrderId(po.getPurchaseOrderId())
                .stream()
                .filter(grn -> GRN_STATUS_CONFIRMED.equalsIgnoreCase(grn.getStatus()))
                .toList();

        Set<UUID> existingGrnIds = existingLinks.stream()
                .map(SupplierInvoiceGrnLink::getGoodsReceiptId)
                .collect(Collectors.toSet());

        List<SupplierInvoiceGrnLink> newLinks = allConfirmedGrns.stream()
                .filter(grn -> !existingGrnIds.contains(grn.getGoodsReceiptId()))
                .map(grn -> SupplierInvoiceGrnLink.builder()
                        .linkId(UUID.randomUUID())
                        .supplierInvoiceId(supplierInvoiceId)
                        .goodsReceiptId(grn.getGoodsReceiptId())
                        .build())
                .toList();
        if (!newLinks.isEmpty()) {
            supplierInvoiceGrnLinkRepository.saveAll(newLinks);
        }

        evaluateThreeWayMatching(invoice, items, po, allConfirmedGrns);

        SupplierInvoice savedInvoice = supplierInvoiceRepository.save(invoice);
        List<SupplierInvoiceItem> savedItems = supplierInvoiceItemRepository.saveAll(items);
        return assembleInvoiceDetail(
                savedInvoice,
                supplier,
                po,
                allConfirmedGrns,
                savedItems,
                loadPaymentHistory(supplierInvoiceId));
    }

    @Override
    @Transactional
    public SupplierInvoiceDetailResponse approveDiscrepancy(
            UUID supplierInvoiceId,
            ApproveSupplierDiscrepancyRequest request,
            UUID actorId) {
        if (request == null || request.approvalNote() == null || request.approvalNote().isBlank()) {
            throw new AppException(AccountsPayableErrorCode.DISCREPANCY_NOTE_REQUIRED);
        }

        SupplierInvoice invoice = supplierInvoiceRepository.findByIdForUpdate(supplierInvoiceId)
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_NOT_FOUND));

        if (invoice.getStatus() == SupplierInvoiceStatus.VOIDED) {
            throw new AppException(AccountsPayableErrorCode.INVOICE_ALREADY_PAID_OR_VOIDED);
        }

        invoice.setDiscrepancyApproved(true);
        invoice.setDiscrepancyApprovalNote(request.approvalNote().trim());
        invoice.setDiscrepancyApprovedBy(actorId);
        invoice.setDiscrepancyApprovedAt(OffsetDateTime.now());

        SupplierInvoice savedInvoice = supplierInvoiceRepository.save(invoice);

        Supplier supplier = supplierRepository.findById(savedInvoice.getSupplierId()).orElse(null);
        PurchaseOrder po = savedInvoice.getPurchaseOrderId() != null
                ? purchaseOrderRepository.findById(savedInvoice.getPurchaseOrderId()).orElse(null)
                : null;
        List<UUID> grnIds = supplierInvoiceGrnLinkRepository.findBySupplierInvoiceId(supplierInvoiceId)
                .stream().map(SupplierInvoiceGrnLink::getGoodsReceiptId).toList();
        List<GoodsReceipt> grns = grnIds.isEmpty() ? List.of() : goodsReceiptRepository.findAllById(grnIds);
        List<SupplierInvoiceItem> items = supplierInvoiceItemRepository.findBySupplierInvoiceId(supplierInvoiceId);

        return assembleInvoiceDetail(savedInvoice, supplier, po, grns, items, loadPaymentHistory(supplierInvoiceId));
    }

    @Override
    @Transactional
    public ProposedPaymentVoucherResponse proposePaymentVoucher(
            ProposeSupplierPaymentVoucherRequest request,
            UUID actorId) {
        Supplier supplier = supplierRepository.findById(request.supplierId())
                .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_NOT_FOUND));

        CashAccount cashAccount = cashAccountRepository.findById(request.cashAccountId())
                .orElseThrow(() -> new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_NOT_FOUND));
        if (cashAccount.getStatus() != CashAccountStatus.ACTIVE) {
            throw new AppException(PaymentVoucherErrorCode.CASH_ACCOUNT_INACTIVE);
        }

        String mode = request.allocationMode() == null || request.allocationMode().isBlank()
                ? "FIFO"
                : request.allocationMode().trim().toUpperCase(Locale.ROOT);
        if (!"FIFO".equals(mode) && !"SPECIFIC".equals(mode)) {
            throw new AppException(
                    PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                    "Chế độ phân bổ phải là FIFO hoặc SPECIFIC");
        }

        List<AllocationPlan> plans;
        BigDecimal totalPayAmount;
        BigDecimal totalDiscountAmount;

        if ("SPECIFIC".equals(mode)) {
            List<ProposedInvoicePaymentLineRequest> specificLines = request.specificLines();
            if (specificLines == null || specificLines.isEmpty()) {
                throw new AppException(
                        PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                        "Cần chọn ít nhất một hóa đơn NCC khi thanh toán đích danh");
            }

            Set<UUID> seenInvoiceIds = new LinkedHashSet<>();
            for (ProposedInvoicePaymentLineRequest line : specificLines) {
                if (!seenInvoiceIds.add(line.supplierInvoiceId())) {
                    throw new AppException(
                            PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                            "Không được chọn trùng cùng một hóa đơn trong một phiếu chi");
                }
            }

            List<UUID> sortedIds = seenInvoiceIds.stream().sorted().toList();
            Map<UUID, SupplierInvoice> lockedInvoices = new LinkedHashMap<>();
            for (UUID invoiceId : sortedIds) {
                SupplierInvoice inv = supplierInvoiceRepository.findByIdForUpdate(invoiceId)
                        .orElseThrow(() -> new AppException(AccountsPayableErrorCode.SUPPLIER_INVOICE_NOT_FOUND));
                lockedInvoices.put(invoiceId, inv);
            }

            Map<UUID, BigDecimal> pendingAllocations = loadPendingAllocatedAmounts(sortedIds);
            plans = new ArrayList<>(specificLines.size());
            BigDecimal sumPay = BigDecimal.ZERO;
            BigDecimal sumDiscount = BigDecimal.ZERO;

            for (ProposedInvoicePaymentLineRequest line : specificLines) {
                SupplierInvoice inv = lockedInvoices.get(line.supplierInvoiceId());
                if (!request.supplierId().equals(inv.getSupplierId())) {
                    throw new AppException(
                            PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                            "Hóa đơn " + inv.getSystemInvoiceCode() + " không thuộc nhà cung cấp đã chọn");
                }
                if (inv.getStatus() != SupplierInvoiceStatus.CONFIRMED
                        || inv.getPaymentStatus() == SupplierInvoicePaymentStatus.PAID
                        || inv.getRemainingAmount().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new AppException(AccountsPayableErrorCode.INVOICE_ALREADY_PAID_OR_VOIDED);
                }
                if (isBlockedByThreeWayMismatch(inv)) {
                    throw new AppException(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH);
                }

                BigDecimal allocAmt = scaleMoney(nvl(line.allocatedAmount()));
                BigDecimal discAmt = scaleMoney(nvl(line.discountAmount()));
                if (allocAmt.compareTo(BigDecimal.ZERO) < 0
                        || discAmt.compareTo(BigDecimal.ZERO) < 0
                        || allocAmt.add(discAmt).compareTo(BigDecimal.ZERO) <= 0) {
                    throw new AppException(
                            PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                            "Số tiền phân bổ hoặc chiết khấu phải lớn hơn 0");
                }

                BigDecimal availableDebt = inv.getRemainingAmount()
                        .subtract(pendingAllocations.getOrDefault(inv.getSupplierInvoiceId(), BigDecimal.ZERO))
                        .max(BigDecimal.ZERO);

                if (allocAmt.add(discAmt).compareTo(availableDebt) > 0) {
                    throw new AppException(AccountsPayableErrorCode.ALLOCATION_EXCEEDS_REMAINING_DEBT);
                }

                sumPay = sumPay.add(allocAmt);
                sumDiscount = sumDiscount.add(discAmt);
                plans.add(new AllocationPlan(inv, allocAmt, discAmt));
            }

            if (request.totalPayAmount() != null
                    && scaleMoney(request.totalPayAmount()).compareTo(sumPay) != 0) {
                throw new AppException(
                        PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                        "Tổng số tiền thanh toán không khớp với tổng các dòng hóa đơn đã chọn");
            }
            if (sumPay.compareTo(BigDecimal.ZERO) <= 0) {
                throw new AppException(
                        PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                        "Tổng số tiền thực chi phải lớn hơn 0");
            }
            totalPayAmount = sumPay;
            totalDiscountAmount = sumDiscount;
        } else {
            totalPayAmount = scaleMoney(nvl(request.totalPayAmount()));
            totalDiscountAmount = scaleMoney(nvl(request.totalDiscountAmount()));
            if (totalPayAmount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new AppException(
                        PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                        "Tổng số tiền thanh toán theo FIFO phải lớn hơn 0");
            }
            if (totalDiscountAmount.compareTo(BigDecimal.ZERO) < 0) {
                throw new AppException(
                        PaymentVoucherErrorCode.INVALID_SUPPLIER_ALLOCATION,
                        "Tổng chiết khấu thanh toán không được âm");
            }

            List<SupplierInvoice> unpaidInvoices = supplierInvoiceRepository
                    .findUnpaidBySupplierForFifo(request.supplierId());
            List<UUID> unpaidIds = unpaidInvoices.stream().map(SupplierInvoice::getSupplierInvoiceId).toList();
            Map<UUID, BigDecimal> pendingAllocations = unpaidIds.isEmpty()
                    ? Map.of()
                    : loadPendingAllocatedAmounts(unpaidIds);

            List<SupplierInvoice> payableInvoices = new ArrayList<>();
            boolean hasBlockedOpenInvoice = false;

            for (SupplierInvoice inv : unpaidInvoices) {
                BigDecimal available = inv.getRemainingAmount()
                        .subtract(pendingAllocations.getOrDefault(inv.getSupplierInvoiceId(), BigDecimal.ZERO))
                        .max(BigDecimal.ZERO);
                if (available.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                if (isBlockedByThreeWayMismatch(inv)) {
                    hasBlockedOpenInvoice = true;
                } else {
                    payableInvoices.add(inv);
                }
            }

            if (payableInvoices.isEmpty()) {
                if (hasBlockedOpenInvoice) {
                    throw new AppException(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH);
                }
                throw new AppException(AccountsPayableErrorCode.INVOICE_ALREADY_PAID_OR_VOIDED);
            }

            BigDecimal totalAvailable = payableInvoices.stream()
                    .map(inv -> inv.getRemainingAmount()
                            .subtract(pendingAllocations.getOrDefault(inv.getSupplierInvoiceId(), BigDecimal.ZERO))
                            .max(BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (totalPayAmount.add(totalDiscountAmount).compareTo(totalAvailable) > 0) {
                throw new AppException(AccountsPayableErrorCode.ALLOCATION_EXCEEDS_REMAINING_DEBT);
            }

            plans = new ArrayList<>();
            BigDecimal remainingPay = totalPayAmount;
            BigDecimal remainingDiscount = totalDiscountAmount;

            for (SupplierInvoice inv : payableInvoices) {
                if (remainingPay.compareTo(BigDecimal.ZERO) == 0
                        && remainingDiscount.compareTo(BigDecimal.ZERO) == 0) {
                    break;
                }
                BigDecimal invAvailable = inv.getRemainingAmount()
                        .subtract(pendingAllocations.getOrDefault(inv.getSupplierInvoiceId(), BigDecimal.ZERO))
                        .max(BigDecimal.ZERO);

                BigDecimal allocCash = remainingPay.min(invAvailable);
                BigDecimal capacityLeft = invAvailable.subtract(allocCash);
                BigDecimal allocDiscount = remainingDiscount.min(capacityLeft);

                if (allocCash.add(allocDiscount).compareTo(BigDecimal.ZERO) > 0) {
                    plans.add(new AllocationPlan(inv, allocCash, allocDiscount));
                    remainingPay = remainingPay.subtract(allocCash);
                    remainingDiscount = remainingDiscount.subtract(allocDiscount);
                }
            }
        }

        SupplierFinanceProfile profile = supplierFinanceProfileRepository.findById(request.supplierId()).orElse(null);
        LocalDate voucherDate = LocalDate.now(VIETNAM_ZONE);
        boolean submitNow = Boolean.TRUE.equals(request.submitImmediately());
        boolean requiresOwnerApproval = totalPayAmount.compareTo(OWNER_APPROVAL_THRESHOLD) > 0;
        String creditAccount = request.paymentMethod() == VoucherPaymentMethod.CASH ? "111" : "112";

        String attachedDocRefs = plans.stream()
                .map(p -> p.invoice().getSystemInvoiceCode() + " (" + p.invoice().getSupplierInvoiceNo() + ")")
                .collect(Collectors.joining(", "));

        String defaultReason = "Thanh toán công nợ NCC " + supplier.getSupplierName() + " theo " + attachedDocRefs;
        String reason = request.reason() != null && !request.reason().isBlank()
                ? request.reason().trim()
                : defaultReason;

        PaymentVoucher voucher = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID())
                .voucherCode(generateUniqueVoucherCode(voucherDate))
                .voucherBook("SQ-" + voucherDate.getYear())
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER)
                .supplierId(supplier.getSupplierId())
                .cashAccountId(cashAccount.getCashAccountId())
                .paymentMethod(request.paymentMethod())
                .debitAccount("331")
                .creditAccount(creditAccount)
                .isPnlCounted(false)
                .voucherDate(voucherDate)
                .amount(totalPayAmount)
                .paymentDiscountAmount(totalDiscountAmount)
                .recipientName(supplier.getSupplierName())
                .recipientAddress(supplier.getAddress())
                .recipientBankName(profile != null ? profile.getBankName() : null)
                .recipientBankAccount(profile != null ? profile.getBankAccountNo() : null)
                .reason(reason)
                .attachedDocCount(plans.size())
                .attachedDocRefs(attachedDocRefs)
                .status(submitNow ? PaymentVoucherStatus.PENDING_APPROVAL : PaymentVoucherStatus.DRAFT)
                .requiresOwnerApproval(requiresOwnerApproval)
                .createdBy(actorId)
                .submittedAt(submitNow ? OffsetDateTime.now() : null)
                .build();

        PaymentVoucher savedVoucher = paymentVoucherRepository.save(voucher);

        List<SupplierPaymentAllocation> allocations = plans.stream()
                .map(plan -> SupplierPaymentAllocation.builder()
                        .allocationId(UUID.randomUUID())
                        .voucherId(savedVoucher.getVoucherId())
                        .supplierInvoiceId(plan.invoice().getSupplierInvoiceId())
                        .allocatedAmount(plan.allocatedAmount())
                        .discountAmount(plan.discountAmount())
                        .status(SupplierAllocationStatus.ACTIVE)
                        .build())
                .toList();

        supplierPaymentAllocationRepository.saveAll(allocations);

        return ProposedPaymentVoucherResponse.builder()
                .voucherId(savedVoucher.getVoucherId())
                .voucherCode(savedVoucher.getVoucherCode())
                .status(savedVoucher.getStatus())
                .amount(savedVoucher.getAmount())
                .discountAmount(savedVoucher.getPaymentDiscountAmount())
                .requiresOwnerApproval(Boolean.TRUE.equals(savedVoucher.getRequiresOwnerApproval()))
                .allocatedInvoiceCount(allocations.size())
                .build();
    }

    // ── Three-Way Matching & Landed Cost Helpers ─────────────────────────────

    private void evaluateThreeWayMatching(
            SupplierInvoice invoice,
            List<SupplierInvoiceItem> items,
            PurchaseOrder po,
            List<GoodsReceipt> linkedGrns) {
        if (po == null) {
            for (SupplierInvoiceItem item : items) {
                item.setPoQtySnapshot(BigDecimal.ZERO);
                item.setGrnQtySnapshot(BigDecimal.ZERO);
                item.setPoUnitCostSnapshot(BigDecimal.ZERO);
                item.setLineMatchStatus(LineMatchStatus.MATCHED);
                item.setMatchNote("Hóa đơn không gắn đơn mua hàng (PO) — chờ rà soát/phê duyệt");
            }
            invoice.setMatchingStatus(ThreeWayMatchStatus.PENDING_REVIEW);
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("hasPurchaseOrder", false);
            summary.put("linkedGrnCodes", List.of());
            summary.put("evaluatedAt", Instant.now().toString());
            summary.put("message", "Hóa đơn nhập trực tiếp không gắn PO, cần rà soát hoặc Chủ cửa hàng phê duyệt trước khi chi tiền.");
            invoice.setMatchingSummary(summary);
            return;
        }

        List<PurchaseOrderItem> poItems = purchaseOrderItemRepository
                .findByPurchaseOrderPurchaseOrderId(po.getPurchaseOrderId());
        Map<UUID, PurchaseOrderItem> poItemsById = poItems.stream()
                .collect(Collectors.toMap(PurchaseOrderItem::getPurchaseOrderItemId, Function.identity(), (a, b) -> a));
        Map<UUID, PurchaseOrderItem> poItemsByVariant = poItems.stream()
                .collect(Collectors.toMap(PurchaseOrderItem::getVariantId, Function.identity(), (a, b) -> a));

        List<GoodsReceipt> allPoConfirmedGrns = goodsReceiptRepository
                .findByPurchaseOrderId(po.getPurchaseOrderId())
                .stream()
                .filter(grn -> GRN_STATUS_CONFIRMED.equalsIgnoreCase(grn.getStatus()))
                .toList();

        Map<UUID, BigDecimal> linkedGrnQtyByVariant = aggregateGrnQtyByVariant(linkedGrns);
        Map<UUID, BigDecimal> allPoConfirmedGrnQtyByVariant = aggregateGrnQtyByVariant(allPoConfirmedGrns);
        Map<UUID, BigDecimal> priorInvoicedByVariant = aggregateConfirmedInvoicedQtyByVariant(
                po.getPurchaseOrderId(),
                invoice.getSupplierInvoiceId());

        Map<UUID, BigDecimal> remainingAvailableGrnByVariant = new HashMap<>();
        for (SupplierInvoiceItem item : items) {
            UUID variantId = item.getVariantId();
            if (!remainingAvailableGrnByVariant.containsKey(variantId)) {
                BigDecimal linkedRaw = linkedGrnQtyByVariant.getOrDefault(variantId, BigDecimal.ZERO);
                BigDecimal allPoConfirmed = allPoConfirmedGrnQtyByVariant.getOrDefault(variantId, BigDecimal.ZERO);
                BigDecimal priorInvoiced = priorInvoicedByVariant.getOrDefault(variantId, BigDecimal.ZERO);
                BigDecimal poRemaining = allPoConfirmed.subtract(priorInvoiced).max(BigDecimal.ZERO);
                remainingAvailableGrnByVariant.put(variantId, linkedRaw.min(poRemaining));
            }
        }

        int matchedLines = 0;
        int qtyMismatchLines = 0;
        int priceMismatchLines = 0;
        BigDecimal totalInvoicedOnCurrentInvoice = BigDecimal.ZERO;
        Map<UUID, BigDecimal> currentInvoicedByVariant = new HashMap<>();

        for (SupplierInvoiceItem item : items) {
            PurchaseOrderItem poItem = null;
            if (item.getPurchaseOrderItemId() != null) {
                poItem = poItemsById.get(item.getPurchaseOrderItemId());
                if (poItem == null || !item.getVariantId().equals(poItem.getVariantId())) {
                    throw new AppException(
                            CommonErrorCode.INVALID_REQUEST_PARAM,
                            "Dòng đơn mua hàng (PO item) không khớp với PO hoặc biến thể sản phẩm");
                }
            } else {
                poItem = poItemsByVariant.get(item.getVariantId());
                if (poItem != null) {
                    item.setPurchaseOrderItemId(poItem.getPurchaseOrderItemId());
                }
            }

            BigDecimal poQty = poItem != null ? nvl(poItem.getQuantityOrdered()) : BigDecimal.ZERO;
            BigDecimal poUnitCost = poItem != null ? nvl(poItem.getUnitCost()) : BigDecimal.ZERO;
            BigDecimal availableGrnQty = remainingAvailableGrnByVariant.getOrDefault(item.getVariantId(), BigDecimal.ZERO);
            BigDecimal invoicedQty = nvl(item.getInvoicedQty());
            BigDecimal invoicedUnitCost = nvl(item.getInvoicedUnitCost());

            item.setPoQtySnapshot(poQty);
            item.setGrnQtySnapshot(availableGrnQty);
            item.setPoUnitCostSnapshot(poUnitCost);

            remainingAvailableGrnByVariant.put(
                    item.getVariantId(),
                    availableGrnQty.subtract(invoicedQty).max(BigDecimal.ZERO));
            currentInvoicedByVariant.merge(item.getVariantId(), invoicedQty, BigDecimal::add);
            totalInvoicedOnCurrentInvoice = totalInvoicedOnCurrentInvoice.add(invoicedQty);

            if (linkedGrns.isEmpty() || invoicedQty.compareTo(availableGrnQty) > 0) {
                item.setLineMatchStatus(LineMatchStatus.QTY_MISMATCH);
                item.setMatchNote(linkedGrns.isEmpty()
                        ? "Chưa có phiếu nhập kho (GRN) xác nhận nào cho PO này"
                        : "Số lượng hóa đơn (" + invoicedQty + ") vượt số lượng thực nhận khả dụng trên GRN (" + availableGrnQty + ")");
                qtyMismatchLines++;
            } else if (poItem == null) {
                item.setLineMatchStatus(LineMatchStatus.QTY_MISMATCH);
                item.setMatchNote("Sản phẩm không tồn tại trong đơn mua hàng " + po.getPoCode());
                qtyMismatchLines++;
            } else if (poUnitCost.compareTo(BigDecimal.ZERO) > 0 && invoicedUnitCost.compareTo(poUnitCost) != 0) {
                item.setLineMatchStatus(LineMatchStatus.PRICE_MISMATCH);
                item.setMatchNote("Đơn giá hóa đơn (" + invoicedUnitCost + ") khác đơn giá trên PO (" + poUnitCost + ")");
                priceMismatchLines++;
            } else {
                item.setLineMatchStatus(LineMatchStatus.MATCHED);
                item.setMatchNote("Khớp PO và phiếu nhập kho");
                matchedLines++;
            }
        }

        ThreeWayMatchStatus headerStatus;
        if (linkedGrns.isEmpty() || qtyMismatchLines > 0 || priceMismatchLines > 0) {
            headerStatus = ThreeWayMatchStatus.MISMATCHED;
        } else {
            Map<UUID, BigDecimal> cumulativeInvoicedByVariant = new HashMap<>(priorInvoicedByVariant);
            currentInvoicedByVariant.forEach((vId, qty) -> cumulativeInvoicedByVariant.merge(vId, qty, BigDecimal::add));

            BigDecimal totalPoOrdered = poItems.stream()
                    .map(pi -> nvl(pi.getQuantityOrdered()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalCumulativeInvoiced = cumulativeInvoicedByVariant.values().stream()
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            boolean allPoItemsCovered = !poItems.isEmpty() && poItems.stream().allMatch(pi ->
                    cumulativeInvoicedByVariant.getOrDefault(pi.getVariantId(), BigDecimal.ZERO)
                            .compareTo(nvl(pi.getQuantityOrdered())) >= 0);

            if (allPoItemsCovered && totalCumulativeInvoiced.compareTo(totalPoOrdered) >= 0) {
                headerStatus = ThreeWayMatchStatus.MATCHED;
            } else {
                headerStatus = ThreeWayMatchStatus.PARTIALLY_MATCHED;
            }
        }

        invoice.setMatchingStatus(headerStatus);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("hasPurchaseOrder", true);
        summary.put("poCode", po.getPoCode());
        summary.put("linkedGrnCodes", linkedGrns.stream().map(GoodsReceipt::getReceiptCode).toList());
        summary.put("matchedLineCount", matchedLines);
        summary.put("qtyMismatchLineCount", qtyMismatchLines);
        summary.put("priceMismatchLineCount", priceMismatchLines);
        summary.put("totalInvoicedQty", totalInvoicedOnCurrentInvoice);
        summary.put("evaluatedAt", Instant.now().toString());
        summary.put("matchingStatus", headerStatus.name());
        invoice.setMatchingSummary(summary);
    }

    private List<BigDecimal> allocateLandedCosts(
            List<LineCalculation> lines,
            BigDecimal goodsSubtotal,
            BigDecimal landedCostAmount) {
        int count = lines.size();
        if (count == 0) {
            return List.of();
        }
        if (landedCostAmount.compareTo(BigDecimal.ZERO) == 0) {
            return Collections.nCopies(count, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        }

        List<BigDecimal> result = new ArrayList<>(count);
        BigDecimal remaining = landedCostAmount;
        boolean useEqualSplit = goodsSubtotal.compareTo(BigDecimal.ZERO) <= 0;

        for (int i = 0; i < count; i++) {
            if (i == count - 1) {
                result.add(remaining.setScale(2, RoundingMode.HALF_UP));
            } else {
                BigDecimal raw;
                if (useEqualSplit) {
                    raw = landedCostAmount.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
                } else {
                    raw = lines.get(i).lineNet()
                            .multiply(landedCostAmount)
                            .divide(goodsSubtotal, 2, RoundingMode.HALF_UP);
                }
                BigDecimal allocated = raw.min(remaining).max(BigDecimal.ZERO);
                result.add(allocated);
                remaining = remaining.subtract(allocated);
            }
        }
        return result;
    }

    private List<GoodsReceipt> resolveAndValidatePoGrns(UUID purchaseOrderId, List<UUID> requestedGrnIds) {
        if (requestedGrnIds == null || requestedGrnIds.isEmpty()) {
            return goodsReceiptRepository.findByPurchaseOrderId(purchaseOrderId).stream()
                    .filter(grn -> GRN_STATUS_CONFIRMED.equalsIgnoreCase(grn.getStatus()))
                    .toList();
        }

        Set<UUID> uniqueIds = new LinkedHashSet<>(requestedGrnIds);
        List<GoodsReceipt> found = goodsReceiptRepository.findAllById(uniqueIds);
        if (found.size() != uniqueIds.size()) {
            throw new AppException(AccountsPayableErrorCode.GOODS_RECEIPT_NOT_FOUND);
        }
        for (GoodsReceipt grn : found) {
            if (!purchaseOrderId.equals(grn.getPurchaseOrderId())
                    || !GRN_STATUS_CONFIRMED.equalsIgnoreCase(grn.getStatus())) {
                throw new AppException(AccountsPayableErrorCode.GOODS_RECEIPT_NOT_FOUND);
            }
        }
        return found;
    }

    private Map<UUID, BigDecimal> aggregateGrnQtyByVariant(List<GoodsReceipt> grns) {
        if (grns == null || grns.isEmpty()) {
            return Map.of();
        }
        Map<UUID, BigDecimal> qtyByVariant = new HashMap<>();
        for (GoodsReceipt grn : grns) {
            List<GoodsReceiptItem> grnItems = goodsReceiptItemRepository.findByGoodsReceiptId(grn.getGoodsReceiptId());
            for (GoodsReceiptItem grnItem : grnItems) {
                qtyByVariant.merge(grnItem.getVariantId(), nvl(grnItem.getQuantity()), BigDecimal::add);
            }
        }
        return qtyByVariant;
    }

    private Map<UUID, BigDecimal> aggregateConfirmedInvoicedQtyByVariant(
            UUID purchaseOrderId,
            UUID excludedInvoiceId) {
        List<SupplierInvoice> priorInvoices = supplierInvoiceRepository
                .findByPurchaseOrderIdAndStatus(purchaseOrderId, SupplierInvoiceStatus.CONFIRMED)
                .stream()
                .filter(inv -> excludedInvoiceId == null || !excludedInvoiceId.equals(inv.getSupplierInvoiceId()))
                .toList();
        if (priorInvoices.isEmpty()) {
            return Map.of();
        }
        List<UUID> priorInvoiceIds = priorInvoices.stream().map(SupplierInvoice::getSupplierInvoiceId).toList();
        List<SupplierInvoiceItem> priorItems = supplierInvoiceItemRepository.findBySupplierInvoiceIdIn(priorInvoiceIds);
        Map<UUID, BigDecimal> invoicedByVariant = new HashMap<>();
        for (SupplierInvoiceItem item : priorItems) {
            invoicedByVariant.merge(item.getVariantId(), nvl(item.getInvoicedQty()), BigDecimal::add);
        }
        return invoicedByVariant;
    }

    private Set<UUID> resolveActiveLinkedGrnIds(List<UUID> grnIds) {
        if (grnIds == null || grnIds.isEmpty()) {
            return Set.of();
        }
        List<SupplierInvoiceGrnLink> links = supplierInvoiceGrnLinkRepository.findByGoodsReceiptIdIn(grnIds);
        if (links.isEmpty()) {
            return Set.of();
        }
        Set<UUID> invoiceIds = links.stream().map(SupplierInvoiceGrnLink::getSupplierInvoiceId).collect(Collectors.toSet());
        Set<UUID> activeInvoiceIds = supplierInvoiceRepository.findAllById(invoiceIds).stream()
                .filter(inv -> inv.getStatus() != SupplierInvoiceStatus.VOIDED)
                .map(SupplierInvoice::getSupplierInvoiceId)
                .collect(Collectors.toSet());
        return links.stream()
                .filter(link -> activeInvoiceIds.contains(link.getSupplierInvoiceId()))
                .map(SupplierInvoiceGrnLink::getGoodsReceiptId)
                .collect(Collectors.toSet());
    }

    private Map<UUID, BigDecimal> loadPendingAllocatedAmounts(List<UUID> invoiceIds) {
        if (invoiceIds == null || invoiceIds.isEmpty()) {
            return Map.of();
        }
        List<SupplierPaymentAllocation> activeAllocations = supplierPaymentAllocationRepository
                .findBySupplierInvoiceIdInAndStatus(invoiceIds, SupplierAllocationStatus.ACTIVE);
        if (activeAllocations.isEmpty()) {
            return Map.of();
        }

        Set<UUID> voucherIds = activeAllocations.stream()
                .map(SupplierPaymentAllocation::getVoucherId)
                .collect(Collectors.toSet());
        Set<UUID> pendingVoucherIds = paymentVoucherRepository.findAllById(voucherIds).stream()
                .filter(v -> PENDING_DISBURSEMENT_STATUSES.contains(v.getStatus()))
                .map(PaymentVoucher::getVoucherId)
                .collect(Collectors.toSet());

        Map<UUID, BigDecimal> result = new HashMap<>();
        for (SupplierPaymentAllocation alloc : activeAllocations) {
            if (pendingVoucherIds.contains(alloc.getVoucherId())) {
                BigDecimal total = nvl(alloc.getAllocatedAmount()).add(nvl(alloc.getDiscountAmount()));
                result.merge(alloc.getSupplierInvoiceId(), total, BigDecimal::add);
            }
        }
        return result;
    }

    private boolean isBlockedByThreeWayMismatch(SupplierInvoice invoice) {
        boolean requiresApproval = invoice.getMatchingStatus() == ThreeWayMatchStatus.MISMATCHED
                || invoice.getMatchingStatus() == ThreeWayMatchStatus.PENDING_REVIEW;
        return requiresApproval && !Boolean.TRUE.equals(invoice.getDiscrepancyApproved());
    }

    private List<SupplierPaymentHistoryItemResponse> loadPaymentHistory(UUID supplierInvoiceId) {
        List<SupplierPaymentAllocation> allocations = supplierPaymentAllocationRepository
                .findBySupplierInvoiceIdAndStatus(supplierInvoiceId, SupplierAllocationStatus.ACTIVE);
        if (allocations.isEmpty()) {
            return List.of();
        }
        Set<UUID> voucherIds = allocations.stream().map(SupplierPaymentAllocation::getVoucherId).collect(Collectors.toSet());
        Map<UUID, PaymentVoucher> voucherMap = paymentVoucherRepository.findAllById(voucherIds).stream()
                .collect(Collectors.toMap(PaymentVoucher::getVoucherId, Function.identity(), (a, b) -> a));

        return allocations.stream()
                .map(alloc -> {
                    PaymentVoucher v = voucherMap.get(alloc.getVoucherId());
                    return SupplierPaymentHistoryItemResponse.builder()
                            .allocationId(alloc.getAllocationId())
                            .voucherId(alloc.getVoucherId())
                            .voucherCode(v != null ? v.getVoucherCode() : null)
                            .voucherStatus(v != null ? v.getStatus() : null)
                            .voucherDate(v != null ? v.getVoucherDate() : null)
                            .paymentMethod(v != null ? v.getPaymentMethod() : null)
                            .allocatedAmount(nvl(alloc.getAllocatedAmount()))
                            .discountAmount(nvl(alloc.getDiscountAmount()))
                            .allocationStatus(alloc.getStatus())
                            .paidAt(v != null ? v.getPaidAt() : null)
                            .build();
                })
                .sorted(Comparator.comparing(
                                SupplierPaymentHistoryItemResponse::voucherDate,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(
                                SupplierPaymentHistoryItemResponse::voucherCode,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    // ── Mapping & Code Generation Helpers ────────────────────────────────────

    private SupplierPayableSummaryResponse toSupplierSummary(
            Supplier supplier,
            SupplierFinanceProfile profile,
            List<SupplierInvoice> invoices,
            LocalDate today,
            LocalDate dueSoonCutoff) {
        BigDecimal totalInvoiced = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalRemaining = BigDecimal.ZERO;
        BigDecimal overdueAmount = BigDecimal.ZERO;
        BigDecimal dueSoonAmount = BigDecimal.ZERO;
        int openInvoiceCount = 0;
        int mismatchedInvoiceCount = 0;

        for (SupplierInvoice inv : invoices) {
            BigDecimal remaining = inv.getRemainingAmount();
            totalInvoiced = totalInvoiced.add(nvl(inv.getTotalAmount()));
            totalPaid = totalPaid.add(nvl(inv.getPaidAmount()));
            totalRemaining = totalRemaining.add(remaining);

            if (inv.getPaymentStatus() != SupplierInvoicePaymentStatus.PAID
                    && remaining.compareTo(BigDecimal.ZERO) > 0) {
                openInvoiceCount++;
                if (inv.getDueDate() != null) {
                    if (inv.getDueDate().isBefore(today)) {
                        overdueAmount = overdueAmount.add(remaining);
                    } else if (!inv.getDueDate().isAfter(dueSoonCutoff)) {
                        dueSoonAmount = dueSoonAmount.add(remaining);
                    }
                }
            }
            if (isBlockedByThreeWayMismatch(inv)) {
                mismatchedInvoiceCount++;
            }
        }

        return SupplierPayableSummaryResponse.builder()
                .supplierId(supplier.getSupplierId())
                .supplierCode(supplier.getSupplierCode())
                .supplierName(supplier.getSupplierName())
                .taxCode(supplier.getTaxCode())
                .phone(supplier.getPhone())
                .email(supplier.getEmail())
                .bankName(profile != null ? profile.getBankName() : null)
                .bankAccountNo(profile != null ? profile.getBankAccountNo() : null)
                .bankAccountHolder(profile != null ? profile.getBankAccountHolder() : null)
                .defaultPaymentTermDays(profile != null && profile.getDefaultPaymentTermDays() != null
                        ? profile.getDefaultPaymentTermDays()
                        : DEFAULT_PAYMENT_TERM_DAYS)
                .totalInvoiced(totalInvoiced)
                .totalPaid(totalPaid)
                .totalRemaining(totalRemaining)
                .overdueAmount(overdueAmount)
                .dueSoonAmount(dueSoonAmount)
                .openInvoiceCount(openInvoiceCount)
                .mismatchedInvoiceCount(mismatchedInvoiceCount)
                .build();
    }

    private SupplierInvoiceListItemResponse toListItemResponse(
            SupplierInvoice inv,
            Supplier supplier,
            PurchaseOrder po,
            LocalDate today) {
        BigDecimal remaining = inv.getRemainingAmount();
        boolean overdue = inv.getStatus() == SupplierInvoiceStatus.CONFIRMED
                && inv.getPaymentStatus() != SupplierInvoicePaymentStatus.PAID
                && remaining.compareTo(BigDecimal.ZERO) > 0
                && inv.getDueDate() != null
                && inv.getDueDate().isBefore(today);

        return SupplierInvoiceListItemResponse.builder()
                .supplierInvoiceId(inv.getSupplierInvoiceId())
                .systemInvoiceCode(inv.getSystemInvoiceCode())
                .supplierId(inv.getSupplierId())
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .purchaseOrderId(inv.getPurchaseOrderId())
                .poCode(po != null ? po.getPoCode() : null)
                .supplierInvoiceNo(inv.getSupplierInvoiceNo())
                .invoiceSymbol(inv.getInvoiceSymbol())
                .invoiceDate(inv.getInvoiceDate())
                .dueDate(inv.getDueDate())
                .goodsSubtotal(nvl(inv.getGoodsSubtotal()))
                .discountAmount(nvl(inv.getDiscountAmount()))
                .vatAmount(nvl(inv.getVatAmount()))
                .landedCostAmount(nvl(inv.getLandedCostAmount()))
                .totalAmount(nvl(inv.getTotalAmount()))
                .paidAmount(nvl(inv.getPaidAmount()))
                .remainingAmount(remaining)
                .matchingStatus(inv.getMatchingStatus())
                .discrepancyApproved(Boolean.TRUE.equals(inv.getDiscrepancyApproved()))
                .paymentStatus(inv.getPaymentStatus())
                .status(inv.getStatus())
                .overdue(overdue)
                .createdAt(inv.getCreatedAt())
                .build();
    }

    private SupplierInvoiceDetailResponse assembleInvoiceDetail(
            SupplierInvoice inv,
            Supplier supplier,
            PurchaseOrder po,
            List<GoodsReceipt> grns,
            List<SupplierInvoiceItem> items,
            List<SupplierPaymentHistoryItemResponse> paymentHistory) {
        List<UUID> grnIds = grns.stream().map(GoodsReceipt::getGoodsReceiptId).toList();
        List<String> grnCodes = grns.stream().map(GoodsReceipt::getReceiptCode).toList();

        List<SupplierInvoiceLineMatchResponse> itemResponses = items.stream()
                .map(item -> SupplierInvoiceLineMatchResponse.builder()
                        .supplierInvoiceItemId(item.getSupplierInvoiceItemId())
                        .purchaseOrderItemId(item.getPurchaseOrderItemId())
                        .variantId(item.getVariantId())
                        .sku(item.getSku())
                        .itemName(item.getItemName())
                        .unit(item.getUnit())
                        .poQtySnapshot(nvl(item.getPoQtySnapshot()))
                        .grnQtySnapshot(nvl(item.getGrnQtySnapshot()))
                        .invoicedQty(nvl(item.getInvoicedQty()))
                        .poUnitCostSnapshot(nvl(item.getPoUnitCostSnapshot()))
                        .invoicedUnitCost(nvl(item.getInvoicedUnitCost()))
                        .discountAmount(nvl(item.getDiscountAmount()))
                        .vatRate(nvl(item.getVatRate()))
                        .vatAmount(nvl(item.getVatAmount()))
                        .allocatedLandedCost(nvl(item.getAllocatedLandedCost()))
                        .lineTotal(nvl(item.getLineTotal()))
                        .lineMatchStatus(item.getLineMatchStatus())
                        .matchNote(item.getMatchNote())
                        .build())
                .toList();

        return SupplierInvoiceDetailResponse.builder()
                .supplierInvoiceId(inv.getSupplierInvoiceId())
                .systemInvoiceCode(inv.getSystemInvoiceCode())
                .supplierId(inv.getSupplierId())
                .supplierCode(supplier != null ? supplier.getSupplierCode() : null)
                .supplierName(supplier != null ? supplier.getSupplierName() : null)
                .supplierTaxCode(supplier != null ? supplier.getTaxCode() : null)
                .purchaseOrderId(inv.getPurchaseOrderId())
                .poCode(po != null ? po.getPoCode() : null)
                .linkedGrnIds(grnIds)
                .linkedGrnCodes(grnCodes)
                .supplierInvoiceNo(inv.getSupplierInvoiceNo())
                .invoiceSymbol(inv.getInvoiceSymbol())
                .invoiceDate(inv.getInvoiceDate())
                .dueDate(inv.getDueDate())
                .goodsSubtotal(nvl(inv.getGoodsSubtotal()))
                .discountAmount(nvl(inv.getDiscountAmount()))
                .vatAmount(nvl(inv.getVatAmount()))
                .landedCostAmount(nvl(inv.getLandedCostAmount()))
                .totalAmount(nvl(inv.getTotalAmount()))
                .paidAmount(nvl(inv.getPaidAmount()))
                .remainingAmount(inv.getRemainingAmount())
                .matchingStatus(inv.getMatchingStatus())
                .matchingSummary(inv.getMatchingSummary())
                .discrepancyApproved(Boolean.TRUE.equals(inv.getDiscrepancyApproved()))
                .discrepancyApprovalNote(inv.getDiscrepancyApprovalNote())
                .discrepancyApprovedBy(inv.getDiscrepancyApprovedBy())
                .discrepancyApprovedAt(inv.getDiscrepancyApprovedAt())
                .paymentStatus(inv.getPaymentStatus())
                .status(inv.getStatus())
                .attachmentUrl(inv.getAttachmentUrl())
                .note(inv.getNote())
                .createdBy(inv.getCreatedBy())
                .createdAt(inv.getCreatedAt())
                .updatedAt(inv.getUpdatedAt())
                .items(itemResponses)
                .paymentHistory(paymentHistory)
                .build();
    }

    private Comparator<SupplierPayableSummaryResponse> supplierSummaryComparator(String sortBy, String direction) {
        Comparator<SupplierPayableSummaryResponse> comparator;
        String field = sortBy == null ? "supplierName" : sortBy.trim();
        comparator = switch (field) {
            case "supplierCode" -> Comparator.comparing(
                    s -> safeLower(s.supplierCode()));
            case "totalInvoiced" -> Comparator.comparing(SupplierPayableSummaryResponse::totalInvoiced);
            case "totalPaid" -> Comparator.comparing(SupplierPayableSummaryResponse::totalPaid);
            case "totalRemaining" -> Comparator.comparing(SupplierPayableSummaryResponse::totalRemaining);
            case "overdueAmount" -> Comparator.comparing(SupplierPayableSummaryResponse::overdueAmount);
            case "dueSoonAmount" -> Comparator.comparing(SupplierPayableSummaryResponse::dueSoonAmount);
            case "openInvoiceCount" -> Comparator.comparingInt(SupplierPayableSummaryResponse::openInvoiceCount);
            case "mismatchedInvoiceCount" -> Comparator.comparingInt(SupplierPayableSummaryResponse::mismatchedInvoiceCount);
            default -> Comparator.comparing(s -> safeLower(s.supplierName()));
        };
        if ("desc".equalsIgnoreCase(direction)) {
            comparator = comparator.reversed();
        }
        return comparator.thenComparing(s -> safeLower(s.supplierCode()));
    }

    private boolean matchesSupplierKeyword(Supplier supplier, String normalizedKeyword) {
        if (normalizedKeyword == null) {
            return true;
        }
        return containsIgnoreCase(supplier.getSupplierCode(), normalizedKeyword)
                || containsIgnoreCase(supplier.getSupplierName(), normalizedKeyword)
                || containsIgnoreCase(supplier.getTaxCode(), normalizedKeyword)
                || containsIgnoreCase(supplier.getPhone(), normalizedKeyword)
                || containsIgnoreCase(supplier.getEmail(), normalizedKeyword);
    }

    private boolean containsIgnoreCase(String value, String lowerKeyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerKeyword);
    }

    private String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim().toLowerCase(Locale.ROOT);
    }

    private String safeLower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private String generateSystemInvoiceCode(LocalDate date) {
        String month = (date != null ? date : LocalDate.now(VIETNAM_ZONE)).format(CODE_MONTH_FORMAT);
        return "SINV-" + month + "-" + randomCodeChars(6);
    }

    private String generateUniqueVoucherCode(LocalDate date) {
        String month = (date != null ? date : LocalDate.now(VIETNAM_ZONE)).format(CODE_MONTH_FORMAT);
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = "DNTT-" + month + "-" + randomCodeChars(4);
            if (!paymentVoucherRepository.existsByVoucherCode(candidate)) {
                return candidate;
            }
        }
        return "DNTT-" + month + "-" + randomCodeChars(6);
    }

    private String randomCodeChars(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private record LineCalculation(
            SupplierInvoiceItemRequest request,
            BigDecimal qty,
            BigDecimal unitCost,
            BigDecimal lineDiscount,
            BigDecimal lineNet,
            BigDecimal vatRate,
            BigDecimal lineVat
    ) {}

    private record AllocationPlan(
            SupplierInvoice invoice,
            BigDecimal allocatedAmount,
            BigDecimal discountAmount
    ) {}
}
