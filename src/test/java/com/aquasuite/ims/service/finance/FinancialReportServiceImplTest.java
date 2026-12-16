package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.crm.response.CustomerDebtProfileDto;
import com.aquasuite.ims.dto.finance.response.CustomerDebtDetailResponse;
import com.aquasuite.ims.dto.finance.response.CustomerDebtSummaryResponse;
import com.aquasuite.ims.dto.finance.response.DebtAgingReportResponse;
import com.aquasuite.ims.dto.finance.response.InventoryValuationReportResponse;
import com.aquasuite.ims.dto.finance.response.InvoiceDebtResponse;
import com.aquasuite.ims.dto.finance.response.PaymentReceiptResponse;
import com.aquasuite.ims.dto.finance.response.PnlDrilldownItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlLineItemResponse;
import com.aquasuite.ims.dto.finance.response.PnlReportResponse;
import com.aquasuite.ims.dto.finance.response.RevenueReportResponse;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.entity.catalog.Brand;
import com.aquasuite.ims.entity.catalog.Category;
import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.entity.finance.PaymentInvoiceAllocation;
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
import com.aquasuite.ims.enums.catalog.BrandStatus;
import com.aquasuite.ims.enums.catalog.CategoryStatus;
import com.aquasuite.ims.enums.catalog.ProductStatus;
import com.aquasuite.ims.enums.catalog.ProductType;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.enums.finance.DebtStatus;
import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentAllocationStatus;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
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
import com.aquasuite.ims.service.finance.impl.FinancialReportServiceImpl;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinancialReportServiceImplTest {

    private static final ZoneOffset VN_OFFSET = ZoneOffset.ofHours(7);

    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private SalesInvoiceRepository salesInvoiceRepository;
    @Mock private ProductRepository productRepository;
    @Mock private ProductVariantRepository productVariantRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private BrandRepository brandRepository;
    @Mock private InventoryRepository inventoryRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private PaymentVoucherRepository paymentVoucherRepository;
    @Mock private SupplierInvoiceRepository supplierInvoiceRepository;
    @Mock private SupplierPaymentAllocationRepository supplierPaymentAllocationRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private PaymentInvoiceAllocationRepository paymentInvoiceAllocationRepository;
    @Mock private PaymentReceiptRefundSettlementRepository paymentReceiptRefundSettlementRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks
    private FinancialReportServiceImpl service;

    @Test
    @SuppressWarnings("unchecked")
    void pnlB02DnnCalculatesAllLinesWithPeriodComparisonAndExcludesNonPnlVouchers() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 10);
        // Previous equal-length period: 2026-11-21 to 2026-11-30
        LocalDate prevFrom = LocalDate.of(2026, 11, 21);
        LocalDate prevTo = LocalDate.of(2026, 11, 30);

        UUID customerId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID currentOrder1Id = UUID.randomUUID();
        UUID currentOrder2Id = UUID.randomUUID();
        UUID cancelledOrderId = UUID.randomUUID();
        UUID prevOrderId = UUID.randomUUID();

        Order currentOrder1 = Order.builder()
                .orderId(currentOrder1Id).orderCode("ORD-CUR-1").customerId(customerId)
                .orderChannel("COUNTER").orderStatus("COMPLETED").paymentStatus("PAID")
                .orderDate(OffsetDateTime.of(2026, 12, 5, 10, 0, 0, 0, VN_OFFSET))
                .subtotal(new BigDecimal("10000000")).shippingFee(new BigDecimal("200000"))
                .discountAmount(new BigDecimal("500000")).totalAmount(new BigDecimal("9700000"))
                .build();
        Order currentOrder2 = Order.builder()
                .orderId(currentOrder2Id).orderCode("ORD-CUR-2").customerId(customerId)
                .orderChannel("ONLINE").orderStatus("PROCESSING").paymentStatus("UNPAID")
                .orderDate(OffsetDateTime.of(2026, 12, 6, 14, 0, 0, 0, VN_OFFSET))
                .subtotal(new BigDecimal("5000000")).shippingFee(BigDecimal.ZERO)
                .discountAmount(BigDecimal.ZERO).totalAmount(new BigDecimal("5000000"))
                .build();
        Order cancelledOrder = Order.builder()
                .orderId(cancelledOrderId).orderCode("ORD-CAN-1").customerId(customerId)
                .orderChannel("ONLINE").orderStatus("CANCELLED").paymentStatus("UNPAID")
                .orderDate(OffsetDateTime.of(2026, 12, 7, 9, 0, 0, 0, VN_OFFSET))
                .subtotal(new BigDecimal("99000000")).discountAmount(BigDecimal.ZERO).totalAmount(new BigDecimal("99000000"))
                .build();
        Order prevOrder = Order.builder()
                .orderId(prevOrderId).orderCode("ORD-PREV-1").customerId(customerId)
                .orderChannel("COUNTER").orderStatus("COMPLETED").paymentStatus("PAID")
                .orderDate(OffsetDateTime.of(2026, 11, 25, 9, 0, 0, 0, VN_OFFSET))
                .subtotal(new BigDecimal("8000000")).shippingFee(BigDecimal.ZERO)
                .discountAmount(BigDecimal.ZERO).totalAmount(new BigDecimal("8000000"))
                .build();

        OrderItem curItem1 = OrderItem.builder()
                .orderItemId(UUID.randomUUID()).orderId(currentOrder1Id).variantId(variantId)
                .quantity(new BigDecimal("2")).unitPrice(new BigDecimal("5000000"))
                .lineTotal(new BigDecimal("10000000")).build();
        OrderItem curItem2 = OrderItem.builder()
                .orderItemId(UUID.randomUUID()).orderId(currentOrder2Id).variantId(variantId)
                .quantity(new BigDecimal("1")).unitPrice(new BigDecimal("5000000"))
                .lineTotal(new BigDecimal("5000000")).build();
        OrderItem prevItem = OrderItem.builder()
                .orderItemId(UUID.randomUUID()).orderId(prevOrderId).variantId(variantId)
                .quantity(new BigDecimal("2")).unitPrice(new BigDecimal("4000000"))
                .lineTotal(new BigDecimal("8000000")).build();

        ProductVariant variant = ProductVariant.builder()
                .variantId(variantId).productId(UUID.randomUUID()).sku("SKU-TOTO-01")
                .variantName("Bồn cầu TOTO").unit("Cái").costPrice(new BigDecimal("3000000"))
                .status(VariantStatus.ACTIVE).build();

        PaymentVoucher opexVoucher = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID()).voucherCode("PC-202612-0001")
                .voucherCategory(PaymentVoucherCategory.OPERATING_EXPENSE)
                .payeeType(PayeeType.OTHER).cashAccountId(UUID.randomUUID())
                .paymentMethod(VoucherPaymentMethod.CASH).debitAccount("642").creditAccount("111")
                .isPnlCounted(true).voucherDate(LocalDate.of(2026, 12, 3))
                .amount(new BigDecimal("1500000")).recipientName("Điện lực")
                .reason("Tiền điện cửa hàng").status(PaymentVoucherStatus.PAID).createdBy(UUID.randomUUID())
                .build();
        PaymentVoucher freightVoucher = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID()).voucherCode("PC-202612-0002")
                .voucherCategory(PaymentVoucherCategory.FREIGHT_LANDED_COST)
                .payeeType(PayeeType.OTHER).cashAccountId(UUID.randomUUID())
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER).debitAccount("641").creditAccount("112")
                .isPnlCounted(true).voucherDate(LocalDate.of(2026, 12, 4))
                .amount(new BigDecimal("300000")).recipientName("Giao hàng nhanh")
                .reason("Phí giao hàng bán").status(PaymentVoucherStatus.PAID).createdBy(UUID.randomUUID())
                .build();
        PaymentVoucher supplierPaymentMustBeExcluded = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID()).voucherCode("PC-202612-0003")
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER).cashAccountId(UUID.randomUUID())
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER).debitAccount("331").creditAccount("112")
                .isPnlCounted(false).voucherDate(LocalDate.of(2026, 12, 5))
                .amount(new BigDecimal("20000000")).recipientName("NCC Inax")
                .reason("Trả nợ NCC").status(PaymentVoucherStatus.PAID).createdBy(UUID.randomUUID())
                .build();
        PaymentVoucher customerRefundMustBeExcluded = PaymentVoucher.builder()
                .voucherId(UUID.randomUUID()).voucherCode("PC-202612-0004")
                .voucherCategory(PaymentVoucherCategory.CUSTOMER_REFUND)
                .payeeType(PayeeType.CUSTOMER).cashAccountId(UUID.randomUUID())
                .paymentMethod(VoucherPaymentMethod.CASH).debitAccount("131").creditAccount("111")
                .isPnlCounted(false).voucherDate(LocalDate.of(2026, 12, 6))
                .amount(new BigDecimal("2000000")).recipientName("Khách A")
                .reason("Hoàn tiền hủy đơn").status(PaymentVoucherStatus.PAID).createdBy(UUID.randomUUID())
                .build();

        when(orderRepository.findAll(any(Specification.class)))
                .thenReturn(List.of(currentOrder1, currentOrder2, cancelledOrder, prevOrder));
        when(orderItemRepository.findByOrderIdIn(any())).thenAnswer(invocation -> {
            List<UUID> ids = invocation.getArgument(0);
            if (ids.contains(currentOrder1Id)) {
                return List.of(curItem1, curItem2);
            }
            return List.of(prevItem);
        });
        when(productVariantRepository.findAllById(any())).thenReturn(List.of(variant));
        when(supplierPaymentAllocationRepository.sumActivePaymentDiscountsBetween(from, to))
                .thenReturn(new BigDecimal("400000"));
        when(supplierPaymentAllocationRepository.sumActivePaymentDiscountsBetween(prevFrom, prevTo))
                .thenReturn(BigDecimal.ZERO);
        when(paymentVoucherRepository.findByStatusAndIsPnlCountedTrueAndVoucherDateBetweenOrderByVoucherDateDesc(
                PaymentVoucherStatus.PAID, from, to))
                .thenReturn(List.of(opexVoucher, freightVoucher, supplierPaymentMustBeExcluded, customerRefundMustBeExcluded));
        when(paymentVoucherRepository.findByStatusAndIsPnlCountedTrueAndVoucherDateBetweenOrderByVoucherDateDesc(
                PaymentVoucherStatus.PAID, prevFrom, prevTo))
                .thenReturn(List.of());

        PnlReportResponse pnl = service.getPnlReport(from, to);

        assertEquals("B02-DNN", pnl.formCode());
        assertEquals(prevFrom, pnl.previousFromDate());
        assertEquals(prevTo, pnl.previousToDate());

        // 01 = (10,000,000 + 200,000) + 5,000,000 = 15,200,000
        assertBigDecimalEquals("15200000", pnl.grossRevenue());
        // 02 = 500,000
        assertBigDecimalEquals("500000", pnl.revenueDeductions());
        // 10 = 15,200,000 - 500,000 = 14,700,000
        assertBigDecimalEquals("14700000", pnl.netRevenue());
        // 11 = (2 + 1) * 3,000,000 = 9,000,000
        assertBigDecimalEquals("9000000", pnl.costOfGoodsSold());
        // 20 = 14,700,000 - 9,000,000 = 5,700,000
        assertBigDecimalEquals("5700000", pnl.grossProfit());
        // 21 = 400,000
        assertBigDecimalEquals("400000", pnl.financialIncome());
        // 24 = 1,500,000 + 300,000 = 1,800,000 (supplier payment & refund excluded)
        assertBigDecimalEquals("1800000", pnl.operatingExpenses());
        // 30 = 5,700,000 + 400,000 - 1,800,000 = 4,300,000
        assertBigDecimalEquals("4300000", pnl.operatingProfit());
        // 50 = 4,300,000
        assertBigDecimalEquals("4300000", pnl.profitBeforeTax());
        assertTrue(pnl.taxNote().contains("Thuế TNDN"));

        Map<String, PnlLineItemResponse> linesByCode = pnl.lines().stream()
                .collect(Collectors.toMap(PnlLineItemResponse::lineCode, Function.identity()));
        assertEquals(9, linesByCode.size());
        // Prev net revenue = 8,000,000 -> change = +6,700,000 (+83.75%)
        assertBigDecimalEquals("8000000", linesByCode.get("10").previousPeriodAmount());
        assertBigDecimalEquals("6700000", linesByCode.get("10").changeAmount());
        assertBigDecimalEquals("83.75", linesByCode.get("10").changePercent());
        assertTrue(linesByCode.get("24").detailNote().contains("1.500.000"));
        assertTrue(linesByCode.get("24").detailNote().contains("300.000"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pnlDrilldownAndInvalidArgumentsWorkAsSpecified() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 10);

        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .orderId(orderId).orderCode("ORD-100").customerId(customerId)
                .orderChannel("COUNTER").orderStatus("COMPLETED").paymentStatus("PAID")
                .orderDate(OffsetDateTime.of(2026, 12, 2, 10, 0, 0, 0, VN_OFFSET))
                .subtotal(new BigDecimal("5000000")).discountAmount(new BigDecimal("250000"))
                .totalAmount(new BigDecimal("4750000")).build();
        Customer customer = Customer.builder()
                .customerId(customerId).customerCode("KH-01").customerName("Công ty Minh Long")
                .phone("0901234567").build();

        when(orderRepository.findAll(any(Specification.class))).thenReturn(List.of(order));
        when(customerRepository.findAllById(any())).thenReturn(List.of(customer));

        List<PnlDrilldownItemResponse> revDrill = service.getPnlDrilldown("01", from, to);
        assertEquals(1, revDrill.size());
        assertEquals("ORD-100", revDrill.getFirst().documentCode());
        assertEquals("Công ty Minh Long", revDrill.getFirst().partnerName());
        assertBigDecimalEquals("5000000", revDrill.getFirst().amount());

        List<PnlDrilldownItemResponse> dedDrill = service.getPnlDrilldown("02", from, to);
        assertEquals(1, dedDrill.size());
        assertBigDecimalEquals("250000", dedDrill.getFirst().amount());

        UUID voucherId = UUID.randomUUID();
        UUID supplierId = UUID.randomUUID();
        UUID supplierInvoiceId = UUID.randomUUID();
        PaymentVoucher apVoucher = PaymentVoucher.builder()
                .voucherId(voucherId).voucherCode("PC-202612-0010")
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER).supplierId(supplierId)
                .cashAccountId(UUID.randomUUID()).paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .debitAccount("331").creditAccount("112").isPnlCounted(false)
                .voucherDate(LocalDate.of(2026, 12, 4)).amount(new BigDecimal("10000000"))
                .recipientName("NCC Viglacera").reason("Thanh toán NCC").status(PaymentVoucherStatus.PAID)
                .createdBy(UUID.randomUUID()).build();
        SupplierPaymentAllocation alloc = SupplierPaymentAllocation.builder()
                .allocationId(UUID.randomUUID()).voucherId(voucherId).supplierInvoiceId(supplierInvoiceId)
                .allocatedAmount(new BigDecimal("10000000")).discountAmount(new BigDecimal("150000"))
                .status(SupplierAllocationStatus.ACTIVE).build();
        SupplierInvoice sInv = SupplierInvoice.builder()
                .supplierInvoiceId(supplierInvoiceId).systemInvoiceCode("SINV-001")
                .supplierInvoiceNo("HD-9988").supplierId(supplierId)
                .invoiceDate(LocalDate.of(2026, 12, 1)).dueDate(LocalDate.of(2026, 12, 31))
                .totalAmount(new BigDecimal("10000000")).createdBy(UUID.randomUUID()).build();
        Supplier supplier = Supplier.builder()
                .supplierId(supplierId).supplierCode("NCC-01").supplierName("Viglacera")
                .build();

        when(paymentVoucherRepository.findByStatusAndVoucherDateBetweenOrderByVoucherDateAsc(
                PaymentVoucherStatus.PAID, from, to)).thenReturn(List.of(apVoucher));
        when(supplierPaymentAllocationRepository.findByVoucherIdInAndStatus(
                any(), eq(SupplierAllocationStatus.ACTIVE))).thenReturn(List.of(alloc));
        when(supplierInvoiceRepository.findAllById(any())).thenReturn(List.of(sInv));
        when(supplierRepository.findAllById(any())).thenReturn(List.of(supplier));

        List<PnlDrilldownItemResponse> finIncomeDrill = service.getPnlDrilldown("21", from, to);
        assertEquals(1, finIncomeDrill.size());
        assertEquals("Viglacera", finIncomeDrill.getFirst().partnerName());
        assertBigDecimalEquals("150000", finIncomeDrill.getFirst().amount());

        AppException invalidLineEx = assertThrows(AppException.class,
                () -> service.getPnlDrilldown("10", from, to));
        assertEquals(FinancialReportErrorCode.INVALID_PNL_LINE_CODE, invalidLineEx.getErrorCode());

        AppException invalidDateEx = assertThrows(AppException.class,
                () -> service.getPnlReport(to, from));
        assertEquals(FinancialReportErrorCode.INVALID_DATE_RANGE, invalidDateEx.getErrorCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void revenueReportGroupsByCategoryAndStaffAccurately() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 10);

        UUID orderId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();
        UUID variant1Id = UUID.randomUUID();
        UUID variant2Id = UUID.randomUUID();
        UUID product1Id = UUID.randomUUID();
        UUID product2Id = UUID.randomUUID();
        UUID catId = UUID.randomUUID();
        UUID brandId = UUID.randomUUID();

        Order order = Order.builder()
                .orderId(orderId).orderCode("ORD-REV-1").customerId(UUID.randomUUID())
                .salesStaffId(staffId).orderChannel("DIRECT_SALES").orderStatus("COMPLETED")
                .paymentStatus("PAID").orderDate(OffsetDateTime.of(2026, 12, 5, 9, 30, 0, 0, VN_OFFSET))
                .subtotal(new BigDecimal("10000000")).discountAmount(new BigDecimal("1000000"))
                .totalAmount(new BigDecimal("9000000")).build();

        OrderItem item1 = OrderItem.builder()
                .orderItemId(UUID.randomUUID()).orderId(orderId).variantId(variant1Id)
                .quantity(new BigDecimal("2")).unitPrice(new BigDecimal("3000000"))
                .lineTotal(new BigDecimal("6000000")).build();
        OrderItem item2 = OrderItem.builder()
                .orderItemId(UUID.randomUUID()).orderId(orderId).variantId(variant2Id)
                .quantity(new BigDecimal("1")).unitPrice(new BigDecimal("4000000"))
                .lineTotal(new BigDecimal("4000000")).build();

        ProductVariant v1 = ProductVariant.builder()
                .variantId(variant1Id).productId(product1Id).sku("SKU-1")
                .variantName("V1").unit("Bộ").costPrice(new BigDecimal("2000000"))
                .status(VariantStatus.ACTIVE).build();
        ProductVariant v2 = ProductVariant.builder()
                .variantId(variant2Id).productId(product2Id).sku("SKU-2")
                .variantName("V2").unit("Cái").costPrice(new BigDecimal("2500000"))
                .status(VariantStatus.ACTIVE).build();

        Product p1 = Product.builder().productId(product1Id).categoryId(catId).brandId(brandId)
                .productCode("SP-1").productName("Sen vòi").productType(ProductType.NORMAL)
                .status(ProductStatus.ACTIVE).build();
        Product p2 = Product.builder().productId(product2Id).categoryId(catId).brandId(brandId)
                .productCode("SP-2").productName("Chậu rửa").productType(ProductType.NORMAL)
                .status(ProductStatus.ACTIVE).build();

        Category cat = Category.builder().categoryId(catId).categoryCode("CAT-1")
                .categoryName("Thiết bị phòng tắm").status(CategoryStatus.ACTIVE).build();
        Brand brand = Brand.builder().brandId(brandId).brandCode("BR-1")
                .brandName("TOTO").status(BrandStatus.ACTIVE).build();

        when(orderRepository.findAll(any(Specification.class))).thenReturn(List.of(order));
        when(orderItemRepository.findByOrderIdIn(any())).thenReturn(List.of(item1, item2));
        when(productVariantRepository.findAllById(any())).thenReturn(List.of(v1, v2));
        when(productRepository.findAllById(any())).thenReturn(List.of(p1, p2));
        when(categoryRepository.findAllById(any())).thenReturn(List.of(cat));
        when(brandRepository.findAllById(any())).thenReturn(List.of(brand));

        RevenueReportResponse byCategory = service.getRevenueReport(from, to, "CATEGORY");
        assertEquals("CATEGORY", byCategory.groupBy());
        assertEquals(1, byCategory.totalOrders());
        assertBigDecimalEquals("9000000", byCategory.netRevenue());
        assertBigDecimalEquals("6500000", byCategory.cogs());
        assertBigDecimalEquals("2500000", byCategory.grossProfit());
        assertEquals(1, byCategory.rows().size());
        assertEquals("Thiết bị phòng tắm", byCategory.rows().getFirst().dimensionLabel());
        assertBigDecimalEquals("3", byCategory.rows().getFirst().quantitySold());

        User staff = new User();
        staff.setId(staffId);
        staff.setUsername("nvban1");
        staff.setFullName("Nguyễn Văn Bán");
        when(userRepository.findAllById(any())).thenReturn(List.of(staff));

        RevenueReportResponse byStaff = service.getRevenueReport(from, to, "STAFF");
        assertEquals(1, byStaff.rows().size());
        assertEquals("Nguyễn Văn Bán", byStaff.rows().getFirst().dimensionLabel());

        AppException invalidGroup = assertThrows(AppException.class,
                () -> service.getRevenueReport(from, to, "INVALID_DIM"));
        assertEquals(CommonErrorCode.INVALID_REQUEST_PARAM, invalidGroup.getErrorCode());
    }

    @Test
    void arAndApDebtAgingClassifyAllFiveBucketsCorrectly() {
        LocalDate asOfDate = LocalDate.of(2026, 12, 5);
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        Order activeOrder = Order.builder()
                .orderId(orderId).orderCode("ORD-AR").customerId(customerId)
                .orderChannel("COUNTER").orderStatus("PROCESSING").paymentStatus("PARTIALLY_PAID")
                .build();
        Customer customer = Customer.builder()
                .customerId(customerId).customerCode("KH-AGING").customerName("Đại lý Hòa Bình")
                .phone("0912345678").build();

        UUID invCurrentId = UUID.randomUUID();
        UUID inv1To30Id = UUID.randomUUID();
        UUID inv31To60Id = UUID.randomUUID();
        UUID inv61To90Id = UUID.randomUUID();
        UUID invOver90Id = UUID.randomUUID();

        SalesInvoice invCurrent = SalesInvoice.builder()
                .invoiceId(invCurrentId).invoiceCode("INV-CUR").orderId(orderId).customerId(customerId)
                .status("ISSUED").dueDate(asOfDate).totalAmount(new BigDecimal("1000000")).build();
        SalesInvoice inv1To30 = SalesInvoice.builder()
                .invoiceId(inv1To30Id).invoiceCode("INV-1-30").orderId(orderId).customerId(customerId)
                .status("DISPATCHED").dueDate(asOfDate.minusDays(15)).totalAmount(new BigDecimal("2000000")).build();
        SalesInvoice inv31To60 = SalesInvoice.builder()
                .invoiceId(inv31To60Id).invoiceCode("INV-31-60").orderId(orderId).customerId(customerId)
                .status("ISSUED").dueDate(asOfDate.minusDays(45)).totalAmount(new BigDecimal("3000000")).build();
        SalesInvoice inv61To90 = SalesInvoice.builder()
                .invoiceId(inv61To90Id).invoiceCode("INV-61-90").orderId(orderId).customerId(customerId)
                .status("ISSUED").dueDate(asOfDate.minusDays(75)).totalAmount(new BigDecimal("4000000")).build();
        SalesInvoice invOver90 = SalesInvoice.builder()
                .invoiceId(invOver90Id).invoiceCode("INV-90P").orderId(orderId).customerId(customerId)
                .status("ISSUED").dueDate(null)
                .issueDate(OffsetDateTime.of(2026, 8, 1, 9, 0, 0, 0, VN_OFFSET))
                .totalAmount(new BigDecimal("5000000")).build();

        // 500,000 allocated directly to inv1To30 -> remaining becomes 1,500,000
        PaymentInvoiceAllocation alloc = PaymentInvoiceAllocation.builder()
                .allocationId(UUID.randomUUID()).transactionId(UUID.randomUUID())
                .orderId(orderId).invoiceId(inv1To30Id)
                .allocatedAmount(new BigDecimal("500000"))
                .allocationStatus(PaymentAllocationStatus.ACTIVE).build();

        when(salesInvoiceRepository.findAll())
                .thenReturn(List.of(invCurrent, inv1To30, inv31To60, inv61To90, invOver90));
        when(orderRepository.findAllById(any())).thenReturn(List.of(activeOrder));
        when(paymentInvoiceAllocationRepository.findByInvoiceIdInAndAllocationStatus(
                any(), eq(PaymentAllocationStatus.ACTIVE))).thenReturn(List.of(alloc));
        when(transactionRepository.findByCustomerIdInAndStatusIgnoreCase(any(), eq("VERIFIED")))
                .thenReturn(List.of());
        when(customerRepository.findAllById(any())).thenReturn(List.of(customer));

        DebtAgingReportResponse ar = service.getDebtAgingReport("AR", asOfDate);
        assertEquals("AR", ar.agingType());
        assertEquals(1, ar.totalPartners());
        assertEquals(5, ar.totalOpenInvoices());
        assertBigDecimalEquals("1000000", ar.totalCurrentAmount());
        assertBigDecimalEquals("1500000", ar.totalOverdue1To30());
        assertBigDecimalEquals("3000000", ar.totalOverdue31To60());
        assertBigDecimalEquals("4000000", ar.totalOverdue61To90());
        assertBigDecimalEquals("5000000", ar.totalOverdueOver90());
        assertBigDecimalEquals("14500000", ar.grandTotalRemaining());

        // Verify unallocated verified receipt on same order does not double-count allocated tx
        UUID rxTxId = alloc.getTransactionId();
        Transaction rxTx = Transaction.builder()
                .transactionId(rxTxId).transactionCode("PT-001").transactionType("RECEIPT")
                .customerId(customerId).orderId(orderId).status("VERIFIED")
                .amount(new BigDecimal("500000")).build();
        when(transactionRepository.findByCustomerIdInAndStatusIgnoreCase(any(), eq("VERIFIED")))
                .thenReturn(List.of(rxTx));
        when(paymentInvoiceAllocationRepository.findByTransactionIdInAndAllocationStatus(
                any(), eq(PaymentAllocationStatus.ACTIVE))).thenReturn(List.of(alloc));
        when(paymentReceiptRefundSettlementRepository.findByReceiptTransactionIdIn(any()))
                .thenReturn(List.of());

        DebtAgingReportResponse arNoDoubleCount = service.getDebtAgingReport("AR", asOfDate);
        assertBigDecimalEquals("14500000", arNoDoubleCount.grandTotalRemaining());

        // AP Aging test
        UUID supplierId = UUID.randomUUID();
        Supplier supplier = Supplier.builder()
                .supplierId(supplierId).supplierCode("NCC-10").supplierName("Inax Việt Nam")
                .phone("02838889999").build();
        SupplierInvoice ap1 = SupplierInvoice.builder()
                .supplierInvoiceId(UUID.randomUUID()).systemInvoiceCode("SINV-1")
                .supplierInvoiceNo("AP-1").supplierId(supplierId)
                .invoiceDate(asOfDate.minusDays(10)).dueDate(asOfDate.plusDays(5))
                .totalAmount(new BigDecimal("3000000")).paidAmount(new BigDecimal("1000000"))
                .paymentStatus(SupplierInvoicePaymentStatus.PARTIALLY_PAID)
                .status(SupplierInvoiceStatus.CONFIRMED).createdBy(UUID.randomUUID()).build();
        SupplierInvoice ap2 = SupplierInvoice.builder()
                .supplierInvoiceId(UUID.randomUUID()).systemInvoiceCode("SINV-2")
                .supplierInvoiceNo("AP-2").supplierId(supplierId)
                .invoiceDate(asOfDate.minusDays(120)).dueDate(asOfDate.minusDays(95))
                .totalAmount(new BigDecimal("6000000")).paidAmount(BigDecimal.ZERO)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED).createdBy(UUID.randomUUID()).build();

        when(supplierInvoiceRepository.findByStatusAndPaymentStatusNotOrderByDueDateAscInvoiceDateAsc(
                SupplierInvoiceStatus.CONFIRMED, SupplierInvoicePaymentStatus.PAID))
                .thenReturn(List.of(ap1, ap2));
        when(supplierRepository.findAllById(any())).thenReturn(List.of(supplier));

        DebtAgingReportResponse ap = service.getDebtAgingReport("AP", asOfDate);
        assertEquals("AP", ap.agingType());
        assertEquals(1, ap.totalPartners());
        assertBigDecimalEquals("2000000", ap.totalCurrentAmount());
        assertBigDecimalEquals("6000000", ap.totalOverdueOver90());
        assertBigDecimalEquals("8000000", ap.grandTotalRemaining());
    }

    @Test
    void inventoryValuationAndExcelPdfExportsAndArReconciliationWorkCorrectly() throws Exception {
        UUID variant1Id = UUID.randomUUID();
        UUID variant2Id = UUID.randomUUID();
        UUID product1Id = UUID.randomUUID();
        UUID cat1Id = UUID.randomUUID();
        UUID brand1Id = UUID.randomUUID();

        Inventory invMain = Inventory.builder()
                .inventoryId(UUID.randomUUID()).variantId(variant1Id).warehouseCode("WH_MAIN")
                .onHandQty(new BigDecimal("10")).reservedQty(new BigDecimal("2")).build();
        Inventory invBranch = Inventory.builder()
                .inventoryId(UUID.randomUUID()).variantId(variant2Id).warehouseCode("WH_BRANCH")
                .onHandQty(new BigDecimal("5")).reservedQty(BigDecimal.ZERO).build();

        ProductVariant v1 = ProductVariant.builder()
                .variantId(variant1Id).productId(product1Id).sku("LAVABO-01")
                .variantName("Trắng sứ").unit("Cái").costPrice(new BigDecimal("1500000"))
                .status(VariantStatus.ACTIVE).build();
        ProductVariant v2 = ProductVariant.builder()
                .variantId(variant2Id).productId(product1Id).sku("LAVABO-02")
                .variantName("Đen nhám").unit("Cái").costPrice(new BigDecimal("2000000"))
                .status(VariantStatus.ACTIVE).build();
        Product prod = Product.builder()
                .productId(product1Id).categoryId(cat1Id).brandId(brand1Id)
                .productCode("LAVABO").productName("Chậu Lavabo")
                .productType(ProductType.NORMAL).status(ProductStatus.ACTIVE).build();
        Category cat = Category.builder().categoryId(cat1Id).categoryCode("CAT-LV")
                .categoryName("Lavabo").status(CategoryStatus.ACTIVE).build();
        Brand brand = Brand.builder().brandId(brand1Id).brandCode("BR-K")
                .brandName("Kohler").status(BrandStatus.ACTIVE).build();

        when(inventoryRepository.findAll()).thenReturn(List.of(invMain, invBranch));
        when(productVariantRepository.findAllById(any())).thenAnswer(inv -> {
            java.util.Collection<UUID> ids = inv.getArgument(0);
            if (ids.contains(variant2Id)) {
                return List.of(v1, v2);
            }
            return List.of(v1);
        });
        when(productRepository.findAllById(any())).thenReturn(List.of(prod));
        when(categoryRepository.findAllById(any())).thenReturn(List.of(cat));
        when(brandRepository.findAllById(any())).thenReturn(List.of(brand));

        InventoryValuationReportResponse fullVal = service.getInventoryValuationReport(null, null, null, null);
        assertEquals(2, fullVal.totalSkuRows());
        assertBigDecimalEquals("15", fullVal.totalOnHandQty());
        assertBigDecimalEquals("2", fullVal.totalReservedQty());
        assertBigDecimalEquals("13", fullVal.totalAvailableQty());
        // 10 * 1,500,000 + 5 * 2,000,000 = 25,000,000
        assertBigDecimalEquals("25000000.00", fullVal.totalInventoryValue());

        InventoryValuationReportResponse whMainVal = service.getInventoryValuationReport("WH_MAIN", cat1Id, brand1Id, "LAVABO");
        assertEquals(1, whMainVal.totalSkuRows());
        assertBigDecimalEquals("15000000.00", whMainVal.totalInventoryValue());

        // Test Excel & PDF export bytes for all 5 report types
        FinancialReportExportService exportService = new FinancialReportExportService(service);

        when(supplierInvoiceRepository.findByStatusAndPaymentStatusNotOrderByDueDateAscInvoiceDateAsc(
                SupplierInvoiceStatus.CONFIRMED, SupplierInvoicePaymentStatus.PAID)).thenReturn(List.of());
        when(salesInvoiceRepository.findAll()).thenReturn(List.of());

        for (String exportType : List.of("REVENUE", "PNL", "AR_AGING", "AP_AGING", "INVENTORY")) {
            StatementDocument xlsx = exportService.exportExcel(
                    exportType, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5),
                    "DAY", LocalDate.of(2026, 12, 5), null, null, null, null);
            assertNotNull(xlsx);
            assertTrue(xlsx.bytes().length > 100, "Excel empty for " + exportType);
            assertEquals('P', (char) xlsx.bytes()[0]);
            assertEquals('K', (char) xlsx.bytes()[1]);
            try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx.bytes()))) {
                assertTrue(wb.getNumberOfSheets() >= 1);
            }

            StatementDocument pdf = exportService.exportPdf(
                    exportType, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5),
                    "DAY", LocalDate.of(2026, 12, 5), null, null, null, null);
            assertNotNull(pdf);
            assertTrue(pdf.bytes().length > 500, "PDF empty for " + exportType);
            assertTrue(new String(pdf.bytes(), 0, 4, StandardCharsets.US_ASCII).startsWith("%PDF"));
        }

        AppException unsupportedEx = assertThrows(AppException.class,
                () -> exportService.exportExcel("UNKNOWN_TYPE", null, null, "DAY", null, null, null, null, null));
        assertEquals(FinancialReportErrorCode.UNSUPPORTED_REPORT_TYPE, unsupportedEx.getErrorCode());

        // Test UC-13.7 AR Reconciliation Minutes PDF
        UUID custId = UUID.fromString("10000000-0000-4000-8000-000000000001");
        CustomerDebtDetailResponse debtDetail = new CustomerDebtDetailResponse(
                new CustomerDebtProfileDto(custId, "KH-001", "Công ty An Khang", "0903118240",
                        "ketoan@ankhang.vn", "CONTRACTOR", "0312456789", "Công ty CP Xây dựng An Khang",
                        List.of("Bắc Ninh"), List.of("Riverside"), BigDecimal.valueOf(500_000_000), 30, "ACTIVE"),
                CustomerDebtSummaryResponse.builder().customerId(custId).customerCode("KH-001")
                        .customerName("Công ty An Khang").creditLimit(BigDecimal.valueOf(500_000_000))
                        .issuedInvoiceReceivable(BigDecimal.valueOf(80_000_000))
                        .outstandingBalance(BigDecimal.valueOf(80_000_000)).overdueBalance(BigDecimal.ZERO)
                        .availableCredit(BigDecimal.valueOf(420_000_000)).debtStatus(DebtStatus.WITHIN_TERM).build(),
                List.of(
                        InvoiceDebtResponse.builder().invoiceId(UUID.randomUUID()).invoiceCode("INV-OLD")
                                .issueDate(OffsetDateTime.of(2026, 11, 15, 10, 0, 0, 0, VN_OFFSET))
                                .dueDate(LocalDate.of(2026, 12, 15)).totalAmount(BigDecimal.valueOf(100_000_000))
                                .verifiedPaidAmount(BigDecimal.valueOf(50_000_000))
                                .outstandingAmount(BigDecimal.valueOf(50_000_000)).build(),
                        InvoiceDebtResponse.builder().invoiceId(UUID.randomUUID()).invoiceCode("INV-NEW")
                                .issueDate(OffsetDateTime.of(2026, 12, 2, 10, 0, 0, 0, VN_OFFSET))
                                .dueDate(LocalDate.of(2027, 1, 2)).totalAmount(BigDecimal.valueOf(30_000_000))
                                .verifiedPaidAmount(BigDecimal.ZERO)
                                .outstandingAmount(BigDecimal.valueOf(30_000_000)).build()),
                List.of(),
                List.of(PaymentReceiptResponse.builder().transactionId(UUID.randomUUID()).transactionCode("PT-OLD")
                        .amount(BigDecimal.valueOf(50_000_000)).paymentMethod("BANK_TRANSFER")
                        .transactionDate(OffsetDateTime.of(2026, 11, 20, 9, 0, 0, 0, VN_OFFSET))
                        .status("VERIFIED").build()),
                List.of(), BigDecimal.ZERO, List.of());

        StatementDocument reconciliationPdf = new StatementPdfService().generateReconciliationMinutes(
                debtDetail, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        assertEquals("bien-ban-doi-chieu-cong-no-KH-001.pdf", reconciliationPdf.fileName());
        assertFalse(reconciliationPdf.bytes().length == 0);
        assertTrue(new String(reconciliationPdf.bytes(), 0, 4, StandardCharsets.US_ASCII).startsWith("%PDF"));
    }

    private static void assertBigDecimalEquals(String expected, BigDecimal actual) {
        assertNotNull(actual, "Expected " + expected + " but was null");
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "Expected " + expected + " but got " + actual);
    }
}
