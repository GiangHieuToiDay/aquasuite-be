package com.aquasuite.ims.service.finance.impl;

import com.aquasuite.ims.dto.finance.response.DebtAgingPartnerRowResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingReportResponse;
import com.aquasuite.ims.dto.finance.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.finance.response.InventoryValuationRowResponse;
import com.aquasuite.ims.dto.finance.response.PnlDrilldownItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlLineItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.RevenueDimensionRowResponse;
import com.aquasuite.ims.dto.finance.response.RevenueReportResponse;
import com.aquasuite.ims.entity.catalog.Brand;
import com.aquasuite.ims.entity.catalog.Category;
import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.entity.finance.PaymentInvoiceAllocation;
import com.aquasuite.ims.entity.finance.PaymentReceiptRefundSettlement;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.entity.finance.Transaction;
import com.aquasuite.ims.entity.iam.User;
import com.aquasuite.ims.entity.inventory.Inventory;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.entity.sales.OrderItem;
import com.aquasuite.ims.entity.sales.SalesInvoice;
import com.aquasuite.ims.enums.finance.PaymentAllocationStatus;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.CommonErrorCode;
import com.aquasuite.ims.exception.finance.FinancialReportErrorCode;
import com.aquasuite.ims.repository.catalog.BrandRepository;
import com.aquasuite.ims.repository.catalog.CategoryRepository;
import com.aquasuite.ims.repository.catalog.ProductRepository;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.repository.finance.PaymentInvoiceAllocationRepository;
import com.aquasuite.ims.repository.finance.PaymentReceiptRefundSettlementRepository;
import com.aquasuite.ims.repository.finance.PaymentVoucherRepository;
import com.aquasuite.ims.repository.finance.SupplierInvoiceRepository;
import com.aquasuite.ims.repository.finance.SupplierPaymentAllocationRepository;
import com.aquasuite.ims.repository.finance.TransactionRepository;
import com.aquasuite.ims.repository.iam.UserRepository;
import com.aquasuite.ims.repository.inventory.InventoryRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.sales.OrderItemRepository;
import com.aquasuite.ims.repository.sales.OrderRepository;
import com.aquasuite.ims.repository.sales.SalesInvoiceRepository;
import com.aquasuite.ims.service.finance.FinancialReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FinancialReportServiceImpl implements FinancialReportService {

    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final DateTimeFormatter VN_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<String> TIME_GROUP_BY = Set.of("DAY", "WEEK", "MONTH", "QUARTER", "YEAR");
    private static final Set<String> VALID_GROUP_BY = Set.of(
            "DAY", "WEEK", "MONTH", "QUARTER", "YEAR",
            "CATEGORY", "BRAND", "PRODUCT", "STAFF", "CHANNEL");
    private static final Set<String> VALID_PNL_DRILLDOWN_LINES = Set.of("01", "02", "11", "21", "24");

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final SalesInvoiceRepository salesInvoiceRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final InventoryRepository inventoryRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final PaymentVoucherRepository paymentVoucherRepository;
    private final SupplierInvoiceRepository supplierInvoiceRepository;
    private final SupplierPaymentAllocationRepository supplierPaymentAllocationRepository;
    private final TransactionRepository transactionRepository;
    private final PaymentInvoiceAllocationRepository paymentInvoiceAllocationRepository;
    private final PaymentReceiptRefundSettlementRepository paymentReceiptRefundSettlementRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public RevenueReportResponse getRevenueReport(LocalDate from, LocalDate to, String groupBy) {
        DateRange range = resolveDateRange(from, to);
        String resolvedGroupBy = (groupBy == null || groupBy.isBlank())
                ? "DAY"
                : groupBy.trim().toUpperCase(Locale.ROOT);
        if (!VALID_GROUP_BY.contains(resolvedGroupBy)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Tiêu chí nhóm báo cáo doanh thu không hợp lệ: " + groupBy);
        }

        List<Order> orders = loadEligibleOrders(range.from(), range.to());
        List<UUID> orderIds = orders.stream().map(Order::getOrderId).filter(Objects::nonNull).toList();
        Map<UUID, List<OrderItem>> itemsByOrder = loadItemsByOrder(orderIds);
        Set<UUID> variantIds = itemsByOrder.values().stream()
                .flatMap(List::stream)
                .map(OrderItem::getVariantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, ProductVariant> variantsById = loadVariantsById(variantIds);

        boolean itemDimension = Set.of("CATEGORY", "BRAND", "PRODUCT").contains(resolvedGroupBy);
        Map<UUID, Product> productsById = Collections.emptyMap();
        Map<UUID, Category> categoriesById = Collections.emptyMap();
        Map<UUID, Brand> brandsById = Collections.emptyMap();
        if (itemDimension && !variantsById.isEmpty()) {
            Set<UUID> productIds = variantsById.values().stream()
                    .map(ProductVariant::getProductId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            productsById = loadProductsById(productIds);
            Set<UUID> categoryIds = productsById.values().stream()
                    .map(Product::getCategoryId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Set<UUID> brandIds = productsById.values().stream()
                    .map(Product::getBrandId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            categoriesById = loadCategoriesById(categoryIds);
            brandsById = loadBrandsById(brandIds);
        }

        Map<UUID, User> usersById = Collections.emptyMap();
        if ("STAFF".equals(resolvedGroupBy)) {
            Set<UUID> staffIds = orders.stream()
                    .map(Order::getSalesStaffId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            usersById = loadUsersById(staffIds);
        }

        Map<String, DimensionAccumulator> buckets = new LinkedHashMap<>();
        BigDecimal totalGross = ZERO;
        BigDecimal totalDiscount = ZERO;
        BigDecimal totalNet = ZERO;
        BigDecimal totalCogs = ZERO;

        for (Order order : orders) {
            List<OrderItem> items = itemsByOrder.getOrDefault(order.getOrderId(), List.of());
            BigDecimal orderGross = grossRevenueOf(order);
            BigDecimal orderDiscount = amount(order.getDiscountAmount());
            BigDecimal orderNet = orderGross.subtract(orderDiscount).max(ZERO);
            BigDecimal orderCogs = calculateOrderCogs(items, variantsById);

            totalGross = totalGross.add(orderGross);
            totalDiscount = totalDiscount.add(orderDiscount);
            totalNet = totalNet.add(orderNet);
            totalCogs = totalCogs.add(orderCogs);

            if (itemDimension) {
                accumulateItemDimension(buckets, resolvedGroupBy, order, items,
                        orderGross, orderDiscount, orderNet, orderCogs,
                        variantsById, productsById, categoriesById, brandsById);
            } else {
                DimensionKeyLabel keyLabel = resolveOrderDimension(order, resolvedGroupBy, usersById);
                BigDecimal qtySum = items.stream()
                        .map(item -> amount(item.getQuantity()))
                        .reduce(ZERO, BigDecimal::add);
                buckets.computeIfAbsent(keyLabel.key(), k -> new DimensionAccumulator(k, keyLabel.label()))
                        .add(order.getOrderId(), qtySum, orderGross, orderDiscount, orderNet, orderCogs);
            }
        }

        final BigDecimal grandNetRevenue = totalNet;
        Comparator<RevenueDimensionRowResponse> comparator = TIME_GROUP_BY.contains(resolvedGroupBy)
                ? Comparator.comparing(RevenueDimensionRowResponse::dimensionKey)
                : Comparator.comparing(RevenueDimensionRowResponse::netRevenue).reversed()
                        .thenComparing(RevenueDimensionRowResponse::dimensionLabel);

        List<RevenueDimensionRowResponse> rows = buckets.values().stream()
                .map(acc -> acc.toResponse(grandNetRevenue))
                .sorted(comparator)
                .toList();

        BigDecimal totalGrossProfit = totalNet.subtract(totalCogs);
        BigDecimal grossMarginPercent = percentOf(totalGrossProfit, totalNet);

        return RevenueReportResponse.builder()
                .fromDate(range.from())
                .toDate(range.to())
                .groupBy(resolvedGroupBy)
                .totalOrders(orders.size())
                .grossRevenue(totalGross)
                .discountAmount(totalDiscount)
                .netRevenue(totalNet)
                .cogs(totalCogs)
                .grossProfit(totalGrossProfit)
                .grossMarginPercent(grossMarginPercent)
                .rows(rows)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PnlReportResponse getPnlReport(LocalDate from, LocalDate to) {
        DateRange currentRange = resolveDateRange(from, to);
        long periodDays = ChronoUnit.DAYS.between(currentRange.from(), currentRange.to()) + 1;
        LocalDate prevTo = currentRange.from().minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(periodDays - 1);

        PnlSnapshot current = computePnlSnapshot(currentRange.from(), currentRange.to());
        PnlSnapshot previous = computePnlSnapshot(prevFrom, prevTo);

        BigDecimal baseNet = current.netRevenue();
        String opexDetailNote = String.format(
                "Chi phí hoạt động: %s | Vận chuyển bán hàng: %s | Quỹ tiền mặt nhỏ: %s (Chỉ tính phiếu chi PAID có isPnlCounted=true; loại trừ trả nợ NCC & hoàn tiền khách)",
                formatPlainAmount(current.opexOperating()),
                formatPlainAmount(current.opexFreight()),
                formatPlainAmount(current.opexPettyCash()));

        List<PnlLineItemResponse> lines = List.of(
                buildPnlLine("01", "Doanh thu bán hàng và cung cấp dịch vụ",
                        "Tổng tiền hàng & phí giao hàng đơn PROCESSING/COMPLETED",
                        current.grossRevenue(), previous.grossRevenue(), baseNet, true,
                        current.eligibleOrderCount() + " đơn hàng hợp lệ"),
                buildPnlLine("02", "Các khoản giảm trừ doanh thu",
                        "Chiết khấu thương mại, giảm giá đơn hàng",
                        current.deductions(), previous.deductions(), baseNet, true,
                        "Chiết khấu / giảm trừ trên đơn hàng"),
                buildPnlLine("10", "Doanh thu thuần về bán hàng và cung cấp dịch vụ",
                        "Mã số 10 = Mã số 01 - Mã số 02",
                        current.netRevenue(), previous.netRevenue(), baseNet, false, null),
                buildPnlLine("11", "Giá vốn hàng bán",
                        "Tổng (Số lượng bán × Giá vốn SKU)",
                        current.cogs(), previous.cogs(), baseNet, true,
                        "Tính theo giá vốn bình quân trên ProductVariant"),
                buildPnlLine("20", "Lợi nhuận gộp về bán hàng và cung cấp dịch vụ",
                        "Mã số 20 = Mã số 10 - Mã số 11",
                        current.grossProfit(), previous.grossProfit(), baseNet, false, null),
                buildPnlLine("21", "Doanh thu hoạt động tài chính",
                        "Chiết khấu thanh toán được hưởng từ NCC (ACTIVE & PAID)",
                        current.financialIncome(), previous.financialIncome(), baseNet, true,
                        "Chiết khấu thanh toán sớm từ Nhà cung cấp"),
                buildPnlLine("24", "Chi phí quản lý kinh doanh / bán hàng",
                        "Tổng phiếu chi PAID có hạch toán P&L (isPnlCounted = true)",
                        current.operatingExpenses(), previous.operatingExpenses(), baseNet, true, opexDetailNote),
                buildPnlLine("30", "Lợi nhuận thuần từ hoạt động kinh doanh",
                        "Mã số 30 = Mã số 20 + Mã số 21 - Mã số 24",
                        current.operatingProfit(), previous.operatingProfit(), baseNet, false, null),
                buildPnlLine("50", "Tổng lợi nhuận kế toán trước thuế",
                        "Mã số 50 = Mã số 30 (chưa bao gồm Thuế TNDN)",
                        current.profitBeforeTax(), previous.profitBeforeTax(), baseNet, false,
                        "Thuế TNDN không tự động ước tính cho đến khi có bút toán quyết toán thuế cuối kỳ")
        );

        String taxNote = "Lưu ý: Thuế TNDN (chỉ tiêu 51/52) và Lợi nhuận sau thuế (chỉ tiêu 60) không tự động ước tính "
                + "hoặc bịa số cho đến khi kế toán lập và ghi nhận bút toán quyết toán thuế cuối kỳ.";

        return PnlReportResponse.builder()
                .formCode("B02-DNN")
                .reportTitle("BÁO CÁO KẾT QUẢ HOẠT ĐỘNG KINH DOANH")
                .fromDate(currentRange.from())
                .toDate(currentRange.to())
                .previousFromDate(prevFrom)
                .previousToDate(prevTo)
                .grossRevenue(current.grossRevenue())
                .revenueDeductions(current.deductions())
                .netRevenue(current.netRevenue())
                .costOfGoodsSold(current.cogs())
                .grossProfit(current.grossProfit())
                .financialIncome(current.financialIncome())
                .operatingExpenses(current.operatingExpenses())
                .operatingProfit(current.operatingProfit())
                .profitBeforeTax(current.profitBeforeTax())
                .netProfitMarginPercent(percentOf(current.operatingProfit(), current.netRevenue()))
                .taxNote(taxNote)
                .lines(lines)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PnlDrilldownItemResponse> getPnlDrilldown(String lineCode, LocalDate from, LocalDate to) {
        String normalizedLine = lineCode == null ? "" : lineCode.trim();
        if (!VALID_PNL_DRILLDOWN_LINES.contains(normalizedLine)) {
            throw new AppException(FinancialReportErrorCode.INVALID_PNL_LINE_CODE, String.valueOf(lineCode));
        }
        DateRange range = resolveDateRange(from, to);

        return switch (normalizedLine) {
            case "01", "02", "11" -> drilldownFromOrders(normalizedLine, range.from(), range.to());
            case "21" -> drilldownFinancialIncome(range.from(), range.to());
            case "24" -> drilldownOperatingExpenses(range.from(), range.to());
            default -> throw new AppException(FinancialReportErrorCode.INVALID_PNL_LINE_CODE, normalizedLine);
        };
    }

    @Override
    @Transactional(readOnly = true)
    public DebtAgingReportResponse getDebtAgingReport(String type, LocalDate asOfDate) {
        String resolvedType = (type == null || type.isBlank())
                ? "AR"
                : type.trim().toUpperCase(Locale.ROOT);
        if (!"AR".equals(resolvedType) && !"AP".equals(resolvedType)) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST_PARAM,
                    "Loại báo cáo tuổi nợ không hợp lệ (chỉ hỗ trợ AR hoặc AP): " + type);
        }
        LocalDate effectiveAsOf = asOfDate != null ? asOfDate : LocalDate.now(VIETNAM_ZONE);

        if ("AR".equals(resolvedType)) {
            return buildArAging(effectiveAsOf);
        }
        return buildApAging(effectiveAsOf);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryValuationReportResponse getInventoryValuationReport(
            String warehouseCode,
            UUID categoryId,
            UUID brandId,
            String keyword) {
        String trimmedWarehouse = trimToNull(warehouseCode);
        String trimmedKeyword = trimToNull(keyword);

        List<Inventory> allInventories = safeList(inventoryRepository.findAll());
        List<Inventory> warehouseFiltered = allInventories.stream()
                .filter(inv -> trimmedWarehouse == null
                        || (inv.getWarehouseCode() != null && inv.getWarehouseCode().equalsIgnoreCase(trimmedWarehouse)))
                .toList();

        Set<UUID> variantIds = warehouseFiltered.stream()
                .map(Inventory::getVariantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, ProductVariant> variantsById = loadVariantsById(variantIds);

        Set<UUID> productIds = variantsById.values().stream()
                .map(ProductVariant::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Product> productsById = loadProductsById(productIds);

        Set<UUID> categoryIds = productsById.values().stream()
                .map(Product::getCategoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> brandIds = productsById.values().stream()
                .map(Product::getBrandId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Category> categoriesById = loadCategoriesById(categoryIds);
        Map<UUID, Brand> brandsById = loadBrandsById(brandIds);

        List<InventoryValuationRowResponse> prelimRows = new ArrayList<>();
        BigDecimal totalOnHand = ZERO;
        BigDecimal totalReserved = ZERO;
        BigDecimal totalAvailable = ZERO;
        BigDecimal totalValue = ZERO;

        for (Inventory inv : warehouseFiltered) {
            ProductVariant variant = variantsById.get(inv.getVariantId());
            Product product = variant != null ? productsById.get(variant.getProductId()) : null;
            UUID rowCategoryId = product != null ? product.getCategoryId() : null;
            UUID rowBrandId = product != null ? product.getBrandId() : null;

            if (categoryId != null && !categoryId.equals(rowCategoryId)) {
                continue;
            }
            if (brandId != null && !brandId.equals(rowBrandId)) {
                continue;
            }

            Category category = rowCategoryId != null ? categoriesById.get(rowCategoryId) : null;
            Brand brand = rowBrandId != null ? brandsById.get(rowBrandId) : null;

            String sku = variant != null ? variant.getSku() : "N/A";
            String productCode = product != null ? product.getProductCode() : null;
            String productName = product != null ? product.getProductName() : "Sản phẩm chưa xác định";
            String variantName = variant != null ? variant.getVariantName() : null;
            String unit = variant != null ? variant.getUnit() : null;
            String categoryName = category != null ? category.getCategoryName() : "Chưa phân loại";
            String brandName = brand != null ? brand.getBrandName() : "Không có thương hiệu";

            if (trimmedKeyword != null && !matchesInventoryKeyword(
                    trimmedKeyword, sku, productCode, productName, variantName,
                    categoryName, brandName, inv.getWarehouseCode())) {
                continue;
            }

            BigDecimal onHand = amount(inv.getOnHandQty());
            BigDecimal reserved = amount(inv.getReservedQty());
            BigDecimal available = onHand.subtract(reserved);
            BigDecimal unitCost = variant != null ? amount(variant.getCostPrice()) : ZERO;
            BigDecimal stockValue = onHand.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);

            totalOnHand = totalOnHand.add(onHand);
            totalReserved = totalReserved.add(reserved);
            totalAvailable = totalAvailable.add(available);
            totalValue = totalValue.add(stockValue);

            prelimRows.add(InventoryValuationRowResponse.builder()
                    .variantId(inv.getVariantId())
                    .sku(sku)
                    .productId(product != null ? product.getProductId() : null)
                    .productCode(productCode)
                    .productName(productName)
                    .variantName(variantName)
                    .unit(unit)
                    .categoryId(rowCategoryId)
                    .categoryName(categoryName)
                    .brandId(rowBrandId)
                    .brandName(brandName)
                    .warehouseCode(inv.getWarehouseCode())
                    .onHandQty(onHand)
                    .reservedQty(reserved)
                    .availableQty(available)
                    .unitCost(unitCost)
                    .totalStockValue(stockValue)
                    .valueSharePercent(ZERO)
                    .build());
        }

        final BigDecimal grandTotalValue = totalValue;
        List<InventoryValuationRowResponse> finalRows = prelimRows.stream()
                .map(row -> InventoryValuationRowResponse.builder()
                        .variantId(row.variantId())
                        .sku(row.sku())
                        .productId(row.productId())
                        .productCode(row.productCode())
                        .productName(row.productName())
                        .variantName(row.variantName())
                        .unit(row.unit())
                        .categoryId(row.categoryId())
                        .categoryName(row.categoryName())
                        .brandId(row.brandId())
                        .brandName(row.brandName())
                        .warehouseCode(row.warehouseCode())
                        .onHandQty(row.onHandQty())
                        .reservedQty(row.reservedQty())
                        .availableQty(row.availableQty())
                        .unitCost(row.unitCost())
                        .totalStockValue(row.totalStockValue())
                        .valueSharePercent(percentOf(row.totalStockValue(), grandTotalValue))
                        .build())
                .sorted(Comparator.comparing(InventoryValuationRowResponse::totalStockValue).reversed()
                        .thenComparing(InventoryValuationRowResponse::sku, Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();

        return InventoryValuationReportResponse.builder()
                .asOfDate(LocalDate.now(VIETNAM_ZONE))
                .warehouseCode(trimmedWarehouse)
                .categoryId(categoryId)
                .brandId(brandId)
                .keyword(trimmedKeyword)
                .totalSkuRows(finalRows.size())
                .totalOnHandQty(totalOnHand)
                .totalReservedQty(totalReserved)
                .totalAvailableQty(totalAvailable)
                .totalInventoryValue(totalValue)
                .rows(finalRows)
                .build();
    }

    // ── Private Helpers: Revenue & P&L ──────────────────────────────────────

    private PnlSnapshot computePnlSnapshot(LocalDate from, LocalDate to) {
        List<Order> orders = loadEligibleOrders(from, to);
        List<UUID> orderIds = orders.stream().map(Order::getOrderId).filter(Objects::nonNull).toList();
        Map<UUID, List<OrderItem>> itemsByOrder = loadItemsByOrder(orderIds);
        Set<UUID> variantIds = itemsByOrder.values().stream()
                .flatMap(List::stream)
                .map(OrderItem::getVariantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, ProductVariant> variantsById = loadVariantsById(variantIds);

        BigDecimal grossRevenue = ZERO;
        BigDecimal deductions = ZERO;
        BigDecimal cogs = ZERO;
        for (Order order : orders) {
            List<OrderItem> items = itemsByOrder.getOrDefault(order.getOrderId(), List.of());
            grossRevenue = grossRevenue.add(grossRevenueOf(order));
            deductions = deductions.add(amount(order.getDiscountAmount()));
            cogs = cogs.add(calculateOrderCogs(items, variantsById));
        }

        BigDecimal netRevenue = grossRevenue.subtract(deductions);
        BigDecimal grossProfit = netRevenue.subtract(cogs);
        BigDecimal financialIncome = amount(supplierPaymentAllocationRepository.sumActivePaymentDiscountsBetween(from, to));

        List<PaymentVoucher> pnlVouchers = loadPnlExpenseVouchers(from, to);
        BigDecimal opexOperating = ZERO;
        BigDecimal opexFreight = ZERO;
        BigDecimal opexPettyCash = ZERO;
        for (PaymentVoucher voucher : pnlVouchers) {
            BigDecimal amt = amount(voucher.getAmount());
            if (voucher.getVoucherCategory() == PaymentVoucherCategory.OPERATING_EXPENSE) {
                opexOperating = opexOperating.add(amt);
            } else if (voucher.getVoucherCategory() == PaymentVoucherCategory.FREIGHT_LANDED_COST) {
                opexFreight = opexFreight.add(amt);
            } else if (voucher.getVoucherCategory() == PaymentVoucherCategory.PETTY_CASH) {
                opexPettyCash = opexPettyCash.add(amt);
            }
        }
        BigDecimal operatingExpenses = opexOperating.add(opexFreight).add(opexPettyCash);
        BigDecimal operatingProfit = grossProfit.add(financialIncome).subtract(operatingExpenses);

        return new PnlSnapshot(
                orders.size(),
                grossRevenue,
                deductions,
                netRevenue,
                cogs,
                grossProfit,
                financialIncome,
                operatingExpenses,
                opexOperating,
                opexFreight,
                opexPettyCash,
                operatingProfit,
                operatingProfit);
    }

    private List<PaymentVoucher> loadPnlExpenseVouchers(LocalDate from, LocalDate to) {
        List<PaymentVoucher> vouchers = safeList(paymentVoucherRepository
                .findByStatusAndIsPnlCountedTrueAndVoucherDateBetweenOrderByVoucherDateDesc(
                        PaymentVoucherStatus.PAID, from, to));
        return vouchers.stream()
                .filter(v -> v.getStatus() == PaymentVoucherStatus.PAID)
                .filter(v -> Boolean.TRUE.equals(v.getIsPnlCounted()))
                .filter(v -> isPnlExpenseCategory(v.getVoucherCategory()))
                .filter(v -> v.getVoucherDate() != null
                        && !v.getVoucherDate().isBefore(from) && !v.getVoucherDate().isAfter(to))
                .toList();
    }

    private static boolean isPnlExpenseCategory(PaymentVoucherCategory category) {
        return category == PaymentVoucherCategory.OPERATING_EXPENSE
                || category == PaymentVoucherCategory.FREIGHT_LANDED_COST
                || category == PaymentVoucherCategory.PETTY_CASH;
    }

    private List<PnlDrilldownItemResponse> drilldownFromOrders(String lineCode, LocalDate from, LocalDate to) {
        List<Order> orders = loadEligibleOrders(from, to);
        if (orders.isEmpty()) {
            return List.of();
        }
        Set<UUID> customerIds = orders.stream()
                .map(Order::getCustomerId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Customer> customersById = loadCustomersById(customerIds);

        Map<UUID, List<OrderItem>> itemsByOrder = Collections.emptyMap();
        Map<UUID, ProductVariant> variantsById = Collections.emptyMap();
        if ("11".equals(lineCode)) {
            List<UUID> orderIds = orders.stream().map(Order::getOrderId).filter(Objects::nonNull).toList();
            itemsByOrder = loadItemsByOrder(orderIds);
            Set<UUID> variantIds = itemsByOrder.values().stream()
                    .flatMap(List::stream)
                    .map(OrderItem::getVariantId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            variantsById = loadVariantsById(variantIds);
        }

        List<PnlDrilldownItemResponse> result = new ArrayList<>();
        for (Order order : orders) {
            Customer customer = order.getCustomerId() != null ? customersById.get(order.getCustomerId()) : null;
            String partnerName = customer != null ? customer.getCustomerName() : "Khách lẻ";
            LocalDate docDate = order.getOrderDate() != null
                    ? order.getOrderDate().atZoneSameInstant(VIETNAM_ZONE).toLocalDate()
                    : from;

            BigDecimal amount;
            String description;
            if ("01".equals(lineCode)) {
                amount = grossRevenueOf(order);
                description = "Doanh thu gộp đơn hàng " + order.getOrderCode() + " (" + order.getOrderStatus() + ")";
            } else if ("02".equals(lineCode)) {
                amount = amount(order.getDiscountAmount());
                if (amount.compareTo(ZERO) <= 0) {
                    continue;
                }
                description = "Chiết khấu / giảm trừ đơn hàng " + order.getOrderCode();
            } else {
                List<OrderItem> items = itemsByOrder.getOrDefault(order.getOrderId(), List.of());
                amount = calculateOrderCogs(items, variantsById);
                description = "Giá vốn hàng bán đơn " + order.getOrderCode() + " (" + items.size() + " dòng SKU)";
            }

            result.add(PnlDrilldownItemResponse.builder()
                    .lineCode(lineCode)
                    .documentType("SALES_ORDER")
                    .documentId(order.getOrderId())
                    .documentCode(order.getOrderCode())
                    .documentDate(docDate)
                    .partnerName(partnerName)
                    .categoryOrChannel(order.getOrderChannel())
                    .amount(amount)
                    .description(description)
                    .build());
        }
        result.sort(Comparator.comparing(PnlDrilldownItemResponse::documentDate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(PnlDrilldownItemResponse::documentCode, Comparator.nullsLast(String::compareToIgnoreCase)));
        return result;
    }

    private List<PnlDrilldownItemResponse> drilldownFinancialIncome(LocalDate from, LocalDate to) {
        List<PaymentVoucher> paidVouchers = safeList(paymentVoucherRepository
                .findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(PaymentVoucherStatus.PAID, from, to));
        List<PaymentVoucher> filteredVouchers = paidVouchers.stream()
                .filter(v -> v.getStatus() == PaymentVoucherStatus.PAID)
                .filter(v -> v.getVoucherDate() != null
                        && !v.getVoucherDate().isBefore(from) && !v.getVoucherDate().isAfter(to))
                .toList();
        if (filteredVouchers.isEmpty()) {
            return List.of();
        }

        Map<UUID, PaymentVoucher> vouchersById = filteredVouchers.stream()
                .collect(Collectors.toMap(PaymentVoucher::getVoucherId, v -> v, (a, b) -> a));
        List<SupplierPaymentAllocation> allocations = safeList(supplierPaymentAllocationRepository
                .findByVoucherIdInAndStatus(vouchersById.keySet(), SupplierAllocationStatus.ACTIVE));

        Set<UUID> invoiceIds = allocations.stream()
                .map(SupplierPaymentAllocation::getSupplierInvoiceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, SupplierInvoice> invoicesById = invoiceIds.isEmpty()
                ? Collections.emptyMap()
                : safeList(supplierInvoiceRepository.findAllById(invoiceIds)).stream()
                        .collect(Collectors.toMap(SupplierInvoice::getSupplierInvoiceId, i -> i, (a, b) -> a));

        Set<UUID> supplierIds = invoicesById.values().stream()
                .map(SupplierInvoice::getSupplierId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Supplier> suppliersById = loadSuppliersById(supplierIds);

        List<PnlDrilldownItemResponse> result = new ArrayList<>();
        for (SupplierPaymentAllocation allocation : allocations) {
            if (allocation.getStatus() != SupplierAllocationStatus.ACTIVE) {
                continue;
            }
            BigDecimal discount = amount(allocation.getDiscountAmount());
            if (discount.compareTo(ZERO) <= 0) {
                continue;
            }
            PaymentVoucher voucher = allocation.getVoucherId() != null ? vouchersById.get(allocation.getVoucherId()) : null;
            if (voucher == null) {
                continue;
            }
            SupplierInvoice invoice = allocation.getSupplierInvoiceId() != null ? invoicesById.get(allocation.getSupplierInvoiceId()) : null;
            Supplier supplier = (invoice != null && invoice.getSupplierId() != null) ? suppliersById.get(invoice.getSupplierId()) : null;
            String partnerName = supplier != null ? supplier.getSupplierName() : voucher.getRecipientName();
            String invoiceRef = invoice != null ? invoice.getSystemInvoiceCode() : String.valueOf(allocation.getSupplierInvoiceId());

            result.add(PnlDrilldownItemResponse.builder()
                    .lineCode("21")
                    .documentType("SUPPLIER_PAYMENT_ALLOCATION")
                    .documentId(allocation.getAllocationId())
                    .documentCode(voucher.getVoucherCode() + " / " + invoiceRef)
                    .documentDate(voucher.getVoucherDate())
                    .partnerName(partnerName)
                    .categoryOrChannel("PAYMENT_DISCOUNT")
                    .amount(discount)
                    .description("Chiết khấu thanh toán NCC cho hóa đơn "
                            + (invoice != null ? invoice.getSupplierInvoiceNo() : invoiceRef))
                    .build());
        }
        result.sort(Comparator.comparing(PnlDrilldownItemResponse::documentDate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(PnlDrilldownItemResponse::documentCode, Comparator.nullsLast(String::compareToIgnoreCase)));
        return result;
    }

    private List<PnlDrilldownItemResponse> drilldownOperatingExpenses(LocalDate from, LocalDate to) {
        return loadPnlExpenseVouchers(from, to).stream()
                .map(voucher -> PnlDrilldownItemResponse.builder()
                        .lineCode("24")
                        .documentType("PAYMENT_VOUCHER")
                        .documentId(voucher.getVoucherId())
                        .documentCode(voucher.getVoucherCode())
                        .documentDate(voucher.getVoucherDate())
                        .partnerName(voucher.getRecipientName())
                        .categoryOrChannel(voucher.getVoucherCategory().name())
                        .amount(amount(voucher.getAmount()))
                        .description(voucher.getReason())
                        .build())
                .sorted(Comparator.comparing(PnlDrilldownItemResponse::documentDate, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(PnlDrilldownItemResponse::documentCode, Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();
    }

    private PnlLineItemResponse buildPnlLine(
            String lineCode,
            String lineName,
            String formulaNote,
            BigDecimal currentAmount,
            BigDecimal previousAmount,
            BigDecimal netRevenueBase,
            boolean drilldownAvailable,
            String detailNote) {
        BigDecimal cur = amount(currentAmount);
        BigDecimal prev = amount(previousAmount);
        BigDecimal changeAmount = cur.subtract(prev);
        BigDecimal changePercent = null;
        if (prev.compareTo(ZERO) != 0) {
            changePercent = changeAmount.multiply(HUNDRED).divide(prev.abs(), 2, RoundingMode.HALF_UP);
        } else if (cur.compareTo(ZERO) == 0) {
            changePercent = ZERO;
        }
        BigDecimal sharePercent = percentOf(cur, netRevenueBase);

        return PnlLineItemResponse.builder()
                .lineCode(lineCode)
                .lineName(lineName)
                .formulaNote(formulaNote)
                .currentPeriodAmount(cur)
                .previousPeriodAmount(prev)
                .changeAmount(changeAmount)
                .changePercent(changePercent)
                .revenueSharePercent(sharePercent)
                .drilldownAvailable(drilldownAvailable)
                .detailNote(detailNote)
                .build();
    }

    private List<Order> loadEligibleOrders(LocalDate from, LocalDate to) {
        OffsetDateTime fromInclusive = from.atStartOfDay(VIETNAM_ZONE).toOffsetDateTime();
        OffsetDateTime toExclusive = to.plusDays(1).atStartOfDay(VIETNAM_ZONE).toOffsetDateTime();
        Specification<Order> spec = (root, query, cb) -> cb.and(
                cb.upper(root.get("orderStatus")).in(List.of("PROCESSING", "COMPLETED")),
                cb.greaterThanOrEqualTo(root.get("orderDate"), fromInclusive),
                cb.lessThan(root.get("orderDate"), toExclusive)
        );
        List<Order> raw = safeList(orderRepository.findAll(spec));
        return raw.stream()
                .filter(o -> isEligibleOrderStatus(o.getOrderStatus()))
                .filter(o -> isWithinDateRange(o.getOrderDate(), from, to))
                .toList();
    }

    private void accumulateItemDimension(
            Map<String, DimensionAccumulator> buckets,
            String groupBy,
            Order order,
            List<OrderItem> items,
            BigDecimal orderGross,
            BigDecimal orderDiscount,
            BigDecimal orderNet,
            BigDecimal orderCogs,
            Map<UUID, ProductVariant> variantsById,
            Map<UUID, Product> productsById,
            Map<UUID, Category> categoriesById,
            Map<UUID, Brand> brandsById) {
        if (items.isEmpty()) {
            buckets.computeIfAbsent("UNSPECIFIED", k -> new DimensionAccumulator(k, "Không có chi tiết dòng hàng"))
                    .add(order.getOrderId(), ZERO, orderGross, orderDiscount, orderNet, orderCogs);
            return;
        }

        List<BigDecimal> weights = new ArrayList<>(items.size());
        BigDecimal totalWeight = ZERO;
        for (OrderItem item : items) {
            BigDecimal w = amount(item.getLineTotal());
            if (w.compareTo(ZERO) <= 0) {
                w = amount(item.getUnitPrice()).multiply(amount(item.getQuantity()));
            }
            weights.add(w);
            totalWeight = totalWeight.add(w);
        }

        BigDecimal remainingGross = orderGross;
        BigDecimal remainingDiscount = orderDiscount;
        BigDecimal remainingNet = orderNet;

        for (int i = 0; i < items.size(); i++) {
            OrderItem item = items.get(i);
            boolean last = (i == items.size() - 1);
            BigDecimal itemGross;
            BigDecimal itemDiscount;
            BigDecimal itemNet;

            if (last) {
                itemGross = remainingGross;
                itemDiscount = remainingDiscount;
                itemNet = remainingNet;
            } else if (totalWeight.compareTo(ZERO) > 0) {
                BigDecimal weight = weights.get(i);
                itemGross = orderGross.multiply(weight).divide(totalWeight, 2, RoundingMode.HALF_UP);
                itemDiscount = orderDiscount.multiply(weight).divide(totalWeight, 2, RoundingMode.HALF_UP);
                itemNet = orderNet.multiply(weight).divide(totalWeight, 2, RoundingMode.HALF_UP);
            } else {
                itemGross = ZERO;
                itemDiscount = ZERO;
                itemNet = ZERO;
            }
            remainingGross = remainingGross.subtract(itemGross);
            remainingDiscount = remainingDiscount.subtract(itemDiscount);
            remainingNet = remainingNet.subtract(itemNet);

            ProductVariant variant = item.getVariantId() != null ? variantsById.get(item.getVariantId()) : null;
            BigDecimal unitCost = variant != null ? amount(variant.getCostPrice()) : ZERO;
            BigDecimal qty = amount(item.getQuantity());
            BigDecimal itemCogs = qty.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);

            DimensionKeyLabel kl = resolveItemDimension(item, groupBy, variant, productsById, categoriesById, brandsById);
            buckets.computeIfAbsent(kl.key(), k -> new DimensionAccumulator(k, kl.label()))
                    .add(order.getOrderId(), qty, itemGross, itemDiscount, itemNet, itemCogs);
        }
    }

    private DimensionKeyLabel resolveOrderDimension(Order order, String groupBy, Map<UUID, User> usersById) {
        LocalDate date = order.getOrderDate().atZoneSameInstant(VIETNAM_ZONE).toLocalDate();
        return switch (groupBy) {
            case "DAY" -> new DimensionKeyLabel(date.toString(), VN_DATE_FMT.format(date));
            case "WEEK" -> {
                int weekYear = date.get(IsoFields.WEEK_BASED_YEAR);
                int week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                String key = String.format("%d-W%02d", weekYear, week);
                String label = String.format("Tuần %02d/%d", week, weekYear);
                yield new DimensionKeyLabel(key, label);
            }
            case "MONTH" -> new DimensionKeyLabel(
                    String.format("%d-%02d", date.getYear(), date.getMonthValue()),
                    String.format("Tháng %02d/%d", date.getMonthValue(), date.getYear()));
            case "QUARTER" -> {
                int q = (date.getMonthValue() - 1) / 3 + 1;
                yield new DimensionKeyLabel(date.getYear() + "-Q" + q, "Quý " + q + "/" + date.getYear());
            }
            case "YEAR" -> new DimensionKeyLabel(String.valueOf(date.getYear()), "Năm " + date.getYear());
            case "STAFF" -> {
                if (order.getSalesStaffId() == null) {
                    yield new DimensionKeyLabel("UNASSIGNED", "Khách tự đặt / Chưa phân công");
                }
                User staff = usersById.get(order.getSalesStaffId());
                String name = staff != null
                        ? (staff.getFullName() != null && !staff.getFullName().isBlank() ? staff.getFullName() : staff.getUsername())
                        : order.getSalesStaffId().toString();
                yield new DimensionKeyLabel(order.getSalesStaffId().toString(), name);
            }
            case "CHANNEL" -> {
                String ch = order.getOrderChannel() != null ? order.getOrderChannel().trim().toUpperCase(Locale.ROOT) : "UNKNOWN";
                String label = switch (ch) {
                    case "COUNTER", "POS" -> "Tại quầy (POS)";
                    case "ONLINE" -> "Trực tuyến (Online)";
                    case "DIRECT_SALES" -> "Bán hàng dự án (Direct Sales)";
                    default -> ch;
                };
                yield new DimensionKeyLabel(ch, label);
            }
            default -> new DimensionKeyLabel("UNKNOWN", "Khác");
        };
    }

    private DimensionKeyLabel resolveItemDimension(
            OrderItem item,
            String groupBy,
            ProductVariant variant,
            Map<UUID, Product> productsById,
            Map<UUID, Category> categoriesById,
            Map<UUID, Brand> brandsById) {
        Product product = variant != null ? productsById.get(variant.getProductId()) : null;
        return switch (groupBy) {
            case "CATEGORY" -> {
                if (product == null || product.getCategoryId() == null) {
                    yield new DimensionKeyLabel("UNCATEGORIZED", "Chưa phân loại");
                }
                Category cat = categoriesById.get(product.getCategoryId());
                String label = cat != null ? cat.getCategoryName() : product.getCategoryId().toString();
                yield new DimensionKeyLabel(product.getCategoryId().toString(), label);
            }
            case "BRAND" -> {
                if (product == null || product.getBrandId() == null) {
                    yield new DimensionKeyLabel("UNBRANDED", "Không có thương hiệu");
                }
                Brand brand = brandsById.get(product.getBrandId());
                String label = brand != null ? brand.getBrandName() : product.getBrandId().toString();
                yield new DimensionKeyLabel(product.getBrandId().toString(), label);
            }
            case "PRODUCT" -> {
                String key = variant != null && variant.getSku() != null
                        ? variant.getSku()
                        : (item.getSku() != null ? item.getSku() : String.valueOf(item.getVariantId()));
                String skuLabel = variant != null ? variant.getSku() : item.getSku();
                String prodName = product != null ? product.getProductName() : item.getProductName();
                String varName = variant != null ? variant.getVariantName() : item.getVariantName();
                StringBuilder label = new StringBuilder();
                if (skuLabel != null && !skuLabel.isBlank()) {
                    label.append(skuLabel).append(" - ");
                }
                label.append(prodName != null ? prodName : "SKU");
                if (varName != null && !varName.isBlank() && !varName.equalsIgnoreCase(prodName)) {
                    label.append(" (").append(varName).append(")");
                }
                yield new DimensionKeyLabel(key, label.toString());
            }
            default -> new DimensionKeyLabel("OTHER", "Khác");
        };
    }

    private BigDecimal grossRevenueOf(Order order) {
        BigDecimal subtotal = amount(order.getSubtotal());
        BigDecimal shipping = amount(order.getShippingFee());
        if (subtotal.compareTo(ZERO) == 0 && amount(order.getTotalAmount()).compareTo(ZERO) > 0) {
            return amount(order.getTotalAmount()).add(amount(order.getDiscountAmount())).add(shipping);
        }
        return subtotal.add(shipping);
    }

    private BigDecimal calculateOrderCogs(List<OrderItem> items, Map<UUID, ProductVariant> variantsById) {
        return items.stream()
                .map(item -> {
                    ProductVariant variant = item.getVariantId() != null ? variantsById.get(item.getVariantId()) : null;
                    BigDecimal unitCost = variant != null ? amount(variant.getCostPrice()) : ZERO;
                    return amount(item.getQuantity()).multiply(unitCost);
                })
                .reduce(ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    // ── Private Helpers: Debt Aging (AR & AP) ───────────────────────────────

    private DebtAgingReportResponse buildArAging(LocalDate asOfDate) {
        List<SalesInvoice> allInvoices = safeList(salesInvoiceRepository.findAll());
        List<SalesInvoice> candidateInvoices = allInvoices.stream()
                .filter(inv -> inv.getStatus() != null
                        && ("ISSUED".equalsIgnoreCase(inv.getStatus().trim())
                        || "DISPATCHED".equalsIgnoreCase(inv.getStatus().trim())))
                .toList();

        if (candidateInvoices.isEmpty()) {
            return emptyDebtAging("AR", asOfDate);
        }

        Set<UUID> orderIds = candidateInvoices.stream()
                .map(SalesInvoice::getOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Order> ordersById = orderIds.isEmpty()
                ? Collections.emptyMap()
                : safeList(orderRepository.findAllById(orderIds)).stream()
                        .collect(Collectors.toMap(Order::getOrderId, o -> o, (a, b) -> a));

        List<SalesInvoice> activeInvoices = candidateInvoices.stream()
                .filter(inv -> {
                    Order order = inv.getOrderId() != null ? ordersById.get(inv.getOrderId()) : null;
                    if (order == null || order.getOrderStatus() == null) {
                        return true;
                    }
                    String st = order.getOrderStatus().trim().toUpperCase(Locale.ROOT);
                    return !"CANCELLED".equals(st) && !"DRAFT".equals(st);
                })
                .toList();

        if (activeInvoices.isEmpty()) {
            return emptyDebtAging("AR", asOfDate);
        }

        List<UUID> invoiceIds = activeInvoices.stream().map(SalesInvoice::getInvoiceId).toList();
        Map<UUID, BigDecimal> allocatedByInvoice = safeList(paymentInvoiceAllocationRepository
                .findByInvoiceIdInAndAllocationStatus(invoiceIds, PaymentAllocationStatus.ACTIVE))
                .stream()
                .collect(Collectors.groupingBy(
                        PaymentInvoiceAllocation::getInvoiceId,
                        Collectors.reducing(ZERO, a -> amount(a.getAllocatedAmount()), BigDecimal::add)));

        // Align with CustomerDebtServiceImpl: unallocated verified receipts on the same order reduce unpaid balance
        Set<UUID> customerIds = activeInvoices.stream()
                .map(SalesInvoice::getCustomerId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, BigDecimal> unallocatedByOrder = computeUnallocatedVerifiedReceiptsByOrder(customerIds);

        // Sort invoices per order by dueDate asc, issueDate asc so unallocated order receipts apply FIFO
        List<SalesInvoice> sortedInvoices = activeInvoices.stream()
                .sorted(Comparator
                        .comparing((SalesInvoice inv) -> resolveInvoiceDueDate(inv, asOfDate))
                        .thenComparing(SalesInvoice::getIssueDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        Map<UUID, Customer> customersById = loadCustomersById(customerIds);
        Map<UUID, AgingAccumulator> accumulators = new LinkedHashMap<>();

        for (SalesInvoice invoice : sortedInvoices) {
            BigDecimal allocatedPaid = allocatedByInvoice.getOrDefault(invoice.getInvoiceId(), ZERO);
            BigDecimal remaining = amount(invoice.getTotalAmount()).subtract(allocatedPaid).max(ZERO);
            if (remaining.compareTo(ZERO) <= 0) {
                continue;
            }
            if (invoice.getOrderId() != null) {
                BigDecimal orderUnallocated = unallocatedByOrder.getOrDefault(invoice.getOrderId(), ZERO);
                if (orderUnallocated.compareTo(ZERO) > 0) {
                    BigDecimal offset = remaining.min(orderUnallocated);
                    remaining = remaining.subtract(offset);
                    unallocatedByOrder.put(invoice.getOrderId(), orderUnallocated.subtract(offset));
                }
            }
            if (remaining.compareTo(ZERO) <= 0) {
                continue;
            }

            LocalDate dueDate = resolveInvoiceDueDate(invoice, asOfDate);
            long overdueDays = ChronoUnit.DAYS.between(dueDate, asOfDate);
            UUID customerId = invoice.getCustomerId();
            Customer customer = customersById.get(customerId);
            String code = customer != null ? customer.getCustomerCode() : "KH";
            String name = customer != null ? customer.getCustomerName() : "Khách hàng";
            String phone = customer != null ? customer.getPhone() : null;

            accumulators.computeIfAbsent(customerId, id -> new AgingAccumulator(id, code, name, phone))
                    .addInvoice(dueDate, overdueDays, remaining);
        }

        return assembleDebtAgingReport("AR", asOfDate, accumulators.values());
    }

    private Map<UUID, BigDecimal> computeUnallocatedVerifiedReceiptsByOrder(Set<UUID> customerIds) {
        if (customerIds.isEmpty()) {
            return new HashMap<>();
        }
        List<Transaction> verifiedReceipts = safeList(transactionRepository
                .findByCustomerIdInAndStatusIgnoreCase(customerIds, "VERIFIED"))
                .stream()
                .filter(tx -> "RECEIPT".equalsIgnoreCase(tx.getTransactionType()))
                .filter(tx -> tx.getOrderId() != null)
                .toList();
        if (verifiedReceipts.isEmpty()) {
            return new HashMap<>();
        }

        List<UUID> txIds = verifiedReceipts.stream().map(Transaction::getTransactionId).toList();
        Map<UUID, BigDecimal> allocatedByTx = safeList(paymentInvoiceAllocationRepository
                .findByTransactionIdInAndAllocationStatus(txIds, PaymentAllocationStatus.ACTIVE))
                .stream()
                .collect(Collectors.groupingBy(
                        PaymentInvoiceAllocation::getTransactionId,
                        Collectors.reducing(ZERO, a -> amount(a.getAllocatedAmount()), BigDecimal::add)));

        Map<UUID, BigDecimal> refundedByTx = safeList(paymentReceiptRefundSettlementRepository
                .findByReceiptTransactionIdIn(txIds))
                .stream()
                .collect(Collectors.groupingBy(
                        PaymentReceiptRefundSettlement::getReceiptTransactionId,
                        Collectors.reducing(ZERO, s -> amount(s.getSettledAmount()), BigDecimal::add)));

        Map<UUID, BigDecimal> unallocatedByOrder = new HashMap<>();
        for (Transaction tx : verifiedReceipts) {
            BigDecimal allocated = allocatedByTx.getOrDefault(tx.getTransactionId(), ZERO);
            BigDecimal refunded = refundedByTx.getOrDefault(tx.getTransactionId(), ZERO);
            BigDecimal unallocated = amount(tx.getAmount()).subtract(allocated).subtract(refunded).max(ZERO);
            if (unallocated.compareTo(ZERO) > 0) {
                unallocatedByOrder.merge(tx.getOrderId(), unallocated, BigDecimal::add);
            }
        }
        return unallocatedByOrder;
    }

    private DebtAgingReportResponse buildApAging(LocalDate asOfDate) {
        List<SupplierInvoice> unpaidInvoices = safeList(supplierInvoiceRepository
                .findByStatusAndPaymentStatusNotOrderByDueDateAscInvoiceDateAsc(
                        SupplierInvoiceStatus.CONFIRMED, SupplierInvoicePaymentStatus.PAID));

        List<SupplierInvoice> activeUnpaid = unpaidInvoices.stream()
                .filter(inv -> inv.getStatus() == SupplierInvoiceStatus.CONFIRMED)
                .filter(inv -> inv.getPaymentStatus() != SupplierInvoicePaymentStatus.PAID)
                .filter(inv -> amount(inv.getTotalAmount()).subtract(amount(inv.getPaidAmount())).compareTo(ZERO) > 0)
                .toList();

        if (activeUnpaid.isEmpty()) {
            return emptyDebtAging("AP", asOfDate);
        }

        Set<UUID> supplierIds = activeUnpaid.stream()
                .map(SupplierInvoice::getSupplierId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Supplier> suppliersById = loadSuppliersById(supplierIds);
        Map<UUID, AgingAccumulator> accumulators = new LinkedHashMap<>();

        for (SupplierInvoice invoice : activeUnpaid) {
            BigDecimal remaining = amount(invoice.getTotalAmount()).subtract(amount(invoice.getPaidAmount())).max(ZERO);
            if (remaining.compareTo(ZERO) <= 0) {
                continue;
            }
            LocalDate dueDate = invoice.getDueDate() != null
                    ? invoice.getDueDate()
                    : (invoice.getInvoiceDate() != null ? invoice.getInvoiceDate() : asOfDate);
            long overdueDays = ChronoUnit.DAYS.between(dueDate, asOfDate);
            UUID supplierId = invoice.getSupplierId();
            Supplier supplier = suppliersById.get(supplierId);
            String code = supplier != null ? supplier.getSupplierCode() : "NCC";
            String name = supplier != null ? supplier.getSupplierName() : "Nhà cung cấp";
            String phone = supplier != null ? supplier.getPhone() : null;

            accumulators.computeIfAbsent(supplierId, id -> new AgingAccumulator(id, code, name, phone))
                    .addInvoice(dueDate, overdueDays, remaining);
        }

        return assembleDebtAgingReport("AP", asOfDate, accumulators.values());
    }

    private DebtAgingReportResponse assembleDebtAgingReport(
            String type,
            LocalDate asOfDate,
            Collection<AgingAccumulator> accumulators) {
        List<DebtAgingPartnerRowResponse> rows = accumulators.stream()
                .map(AgingAccumulator::toResponse)
                .filter(row -> row.totalRemaining().compareTo(ZERO) > 0)
                .sorted(Comparator.comparing(DebtAgingPartnerRowResponse::totalRemaining).reversed()
                        .thenComparing(Comparator.comparingLong(DebtAgingPartnerRowResponse::maxOverdueDays).reversed())
                        .thenComparing(DebtAgingPartnerRowResponse::partnerName, Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();

        long openInvoices = 0;
        BigDecimal totalCurrent = ZERO;
        BigDecimal total1To30 = ZERO;
        BigDecimal total31To60 = ZERO;
        BigDecimal total61To90 = ZERO;
        BigDecimal totalOver90 = ZERO;
        BigDecimal grandTotal = ZERO;

        for (DebtAgingPartnerRowResponse row : rows) {
            openInvoices += row.openInvoiceCount();
            totalCurrent = totalCurrent.add(row.currentAmount());
            total1To30 = total1To30.add(row.overdue1To30());
            total31To60 = total31To60.add(row.overdue31To60());
            total61To90 = total61To90.add(row.overdue61To90());
            totalOver90 = totalOver90.add(row.overdueOver90());
            grandTotal = grandTotal.add(row.totalRemaining());
        }

        return DebtAgingReportResponse.builder()
                .agingType(type)
                .asOfDate(asOfDate)
                .totalPartners(rows.size())
                .totalOpenInvoices(openInvoices)
                .totalCurrentAmount(totalCurrent)
                .totalOverdue1To30(total1To30)
                .totalOverdue31To60(total31To60)
                .totalOverdue61To90(total61To90)
                .totalOverdueOver90(totalOver90)
                .grandTotalRemaining(grandTotal)
                .rows(rows)
                .build();
    }

    private DebtAgingReportResponse emptyDebtAging(String type, LocalDate asOfDate) {
        return DebtAgingReportResponse.builder()
                .agingType(type)
                .asOfDate(asOfDate)
                .totalPartners(0)
                .totalOpenInvoices(0)
                .totalCurrentAmount(ZERO)
                .totalOverdue1To30(ZERO)
                .totalOverdue31To60(ZERO)
                .totalOverdue61To90(ZERO)
                .totalOverdueOver90(ZERO)
                .grandTotalRemaining(ZERO)
                .rows(List.of())
                .build();
    }

    private LocalDate resolveInvoiceDueDate(SalesInvoice invoice, LocalDate fallbackDate) {
        if (invoice.getDueDate() != null) {
            return invoice.getDueDate();
        }
        if (invoice.getIssueDate() != null) {
            return invoice.getIssueDate().atZoneSameInstant(VIETNAM_ZONE).toLocalDate();
        }
        if (invoice.getSignedAt() != null) {
            return invoice.getSignedAt().atZoneSameInstant(VIETNAM_ZONE).toLocalDate();
        }
        return fallbackDate;
    }

    // ── Private Helpers: Reference Lookups & Utilities ──────────────────────

    private DateRange resolveDateRange(LocalDate from, LocalDate to) {
        LocalDate effectiveTo = to != null ? to : LocalDate.now(VIETNAM_ZONE);
        LocalDate effectiveFrom = from != null ? from : effectiveTo.withDayOfMonth(1);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new AppException(FinancialReportErrorCode.INVALID_DATE_RANGE);
        }
        return new DateRange(effectiveFrom, effectiveTo);
    }

    private Map<UUID, List<OrderItem>> loadItemsByOrder(List<UUID> orderIds) {
        if (orderIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(orderItemRepository.findByOrderIdIn(orderIds)).stream()
                .collect(Collectors.groupingBy(OrderItem::getOrderId));
    }

    private Map<UUID, ProductVariant> loadVariantsById(Set<UUID> variantIds) {
        if (variantIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(productVariantRepository.findAllById(variantIds)).stream()
                .collect(Collectors.toMap(ProductVariant::getVariantId, v -> v, (a, b) -> a));
    }

    private Map<UUID, Product> loadProductsById(Set<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(productRepository.findAllById(productIds)).stream()
                .collect(Collectors.toMap(Product::getProductId, p -> p, (a, b) -> a));
    }

    private Map<UUID, Category> loadCategoriesById(Set<UUID> categoryIds) {
        if (categoryIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(categoryRepository.findAllById(categoryIds)).stream()
                .collect(Collectors.toMap(Category::getCategoryId, c -> c, (a, b) -> a));
    }

    private Map<UUID, Brand> loadBrandsById(Set<UUID> brandIds) {
        if (brandIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(brandRepository.findAllById(brandIds)).stream()
                .collect(Collectors.toMap(Brand::getBrandId, b -> b, (a, b) -> a));
    }

    private Map<UUID, Customer> loadCustomersById(Set<UUID> customerIds) {
        if (customerIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(customerRepository.findAllById(customerIds)).stream()
                .collect(Collectors.toMap(Customer::getCustomerId, c -> c, (a, b) -> a));
    }

    private Map<UUID, Supplier> loadSuppliersById(Set<UUID> supplierIds) {
        if (supplierIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(supplierRepository.findAllById(supplierIds)).stream()
                .collect(Collectors.toMap(Supplier::getSupplierId, s -> s, (a, b) -> a));
    }

    private Map<UUID, User> loadUsersById(Set<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return safeList(userRepository.findAllById(userIds)).stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
    }

    private static boolean isEligibleOrderStatus(String status) {
        return status != null
                && ("PROCESSING".equalsIgnoreCase(status.trim()) || "COMPLETED".equalsIgnoreCase(status.trim()));
    }

    private static boolean isWithinDateRange(OffsetDateTime dt, LocalDate from, LocalDate to) {
        if (dt == null) {
            return false;
        }
        LocalDate date = dt.atZoneSameInstant(VIETNAM_ZONE).toLocalDate();
        return !date.isBefore(from) && !date.isAfter(to);
    }

    private static boolean matchesInventoryKeyword(String keyword, String... fields) {
        String lower = keyword.toLowerCase(Locale.ROOT);
        for (String field : fields) {
            if (field != null && field.toLowerCase(Locale.ROOT).contains(lower)) {
                return true;
            }
        }
        return false;
    }

    private static BigDecimal percentOf(BigDecimal part, BigDecimal total) {
        if (total == null || total.compareTo(ZERO) == 0 || part == null) {
            return ZERO;
        }
        return part.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal amount(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String formatPlainAmount(BigDecimal value) {
        return String.format(Locale.forLanguageTag("vi-VN"), "%,.0f đ", amount(value));
    }

    private static <T> List<T> safeList(List<T> input) {
        return input == null ? Collections.emptyList() : input;
    }

    private record DateRange(LocalDate from, LocalDate to) {}

    private record DimensionKeyLabel(String key, String label) {}

    private record PnlSnapshot(
            long eligibleOrderCount,
            BigDecimal grossRevenue,
            BigDecimal deductions,
            BigDecimal netRevenue,
            BigDecimal cogs,
            BigDecimal grossProfit,
            BigDecimal financialIncome,
            BigDecimal operatingExpenses,
            BigDecimal opexOperating,
            BigDecimal opexFreight,
            BigDecimal opexPettyCash,
            BigDecimal operatingProfit,
            BigDecimal profitBeforeTax) {}

    private static final class DimensionAccumulator {
        private final String key;
        private final String label;
        private final Set<UUID> orderIds = new HashSet<>();
        private BigDecimal quantitySold = ZERO;
        private BigDecimal grossRevenue = ZERO;
        private BigDecimal discountAmount = ZERO;
        private BigDecimal netRevenue = ZERO;
        private BigDecimal cogs = ZERO;

        private DimensionAccumulator(String key, String label) {
            this.key = key;
            this.label = label;
        }

        void add(UUID orderId, BigDecimal qty, BigDecimal gross, BigDecimal discount, BigDecimal net, BigDecimal cogsAmt) {
            if (orderId != null) {
                orderIds.add(orderId);
            }
            this.quantitySold = this.quantitySold.add(amount(qty));
            this.grossRevenue = this.grossRevenue.add(amount(gross));
            this.discountAmount = this.discountAmount.add(amount(discount));
            this.netRevenue = this.netRevenue.add(amount(net));
            this.cogs = this.cogs.add(amount(cogsAmt));
        }

        RevenueDimensionRowResponse toResponse(BigDecimal grandNetRevenue) {
            BigDecimal grossProfit = netRevenue.subtract(cogs);
            return RevenueDimensionRowResponse.builder()
                    .dimensionKey(key)
                    .dimensionLabel(label)
                    .orderCount(orderIds.size())
                    .quantitySold(quantitySold)
                    .grossRevenue(grossRevenue)
                    .discountAmount(discountAmount)
                    .netRevenue(netRevenue)
                    .cogs(cogs)
                    .grossProfit(grossProfit)
                    .grossMarginPercent(percentOf(grossProfit, netRevenue))
                    .revenueSharePercent(percentOf(netRevenue, grandNetRevenue))
                    .build();
        }
    }

    private static final class AgingAccumulator {
        private final UUID partnerId;
        private final String partnerCode;
        private final String partnerName;
        private final String phone;
        private long openInvoiceCount = 0;
        private LocalDate earliestDueDate = null;
        private long maxOverdueDays = 0;
        private BigDecimal currentAmount = ZERO;
        private BigDecimal overdue1To30 = ZERO;
        private BigDecimal overdue31To60 = ZERO;
        private BigDecimal overdue61To90 = ZERO;
        private BigDecimal overdueOver90 = ZERO;
        private BigDecimal totalRemaining = ZERO;

        private AgingAccumulator(UUID partnerId, String partnerCode, String partnerName, String phone) {
            this.partnerId = partnerId;
            this.partnerCode = partnerCode;
            this.partnerName = partnerName;
            this.phone = phone;
        }

        void addInvoice(LocalDate dueDate, long overdueDays, BigDecimal remaining) {
            openInvoiceCount++;
            if (dueDate != null && (earliestDueDate == null || dueDate.isBefore(earliestDueDate))) {
                earliestDueDate = dueDate;
            }
            if (overdueDays > maxOverdueDays) {
                maxOverdueDays = overdueDays;
            }
            if (overdueDays <= 0) {
                currentAmount = currentAmount.add(remaining);
            } else if (overdueDays <= 30) {
                overdue1To30 = overdue1To30.add(remaining);
            } else if (overdueDays <= 60) {
                overdue31To60 = overdue31To60.add(remaining);
            } else if (overdueDays <= 90) {
                overdue61To90 = overdue61To90.add(remaining);
            } else {
                overdueOver90 = overdueOver90.add(remaining);
            }
            totalRemaining = totalRemaining.add(remaining);
        }

        DebtAgingPartnerRowResponse toResponse() {
            return DebtAgingPartnerRowResponse.builder()
                    .partnerId(partnerId)
                    .partnerCode(partnerCode)
                    .partnerName(partnerName)
                    .phone(phone)
                    .openInvoiceCount(openInvoiceCount)
                    .earliestDueDate(earliestDueDate)
                    .maxOverdueDays(maxOverdueDays)
                    .currentAmount(currentAmount)
                    .overdue1To30(overdue1To30)
                    .overdue31To60(overdue31To60)
                    .overdue61To90(overdue61To90)
                    .overdueOver90(overdueOver90)
                    .totalRemaining(totalRemaining)
                    .build();
        }
    }
}
