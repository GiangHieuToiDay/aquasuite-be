package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.request.ApproveSupplierDiscrepancyRequest;
import com.aquasuite.ims.dto.finance.request.CreateSupplierInvoiceRequest;
import com.aquasuite.ims.dto.finance.request.ProposeSupplierPaymentVoucherRequest;
import com.aquasuite.ims.dto.finance.request.ProposedInvoicePaymentLineRequest;
import com.aquasuite.ims.dto.finance.request.SupplierInvoiceItemRequest;
import com.aquasuite.ims.dto.finance.response.ProposedPaymentVoucherResponse;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.dto.finance.response.SupplierInvoiceDetailResponse;
import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.entity.finance.PaymentVoucher;
import com.aquasuite.ims.entity.finance.SupplierFinanceProfile;
import com.aquasuite.ims.entity.finance.SupplierInvoice;
import com.aquasuite.ims.entity.finance.SupplierInvoiceItem;
import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.entity.inventory.GoodsReceipt;
import com.aquasuite.ims.entity.inventory.GoodsReceiptItem;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.purchasing.PurchaseOrder;
import com.aquasuite.ims.entity.purchasing.PurchaseOrderItem;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import com.aquasuite.ims.enums.finance.LineMatchStatus;
import com.aquasuite.ims.enums.finance.PayeeType;
import com.aquasuite.ims.enums.finance.PaymentVoucherCategory;
import com.aquasuite.ims.enums.finance.PaymentVoucherStatus;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoicePaymentStatus;
import com.aquasuite.ims.enums.finance.SupplierInvoiceStatus;
import com.aquasuite.ims.enums.finance.ThreeWayMatchStatus;
import com.aquasuite.ims.enums.finance.VoucherPaymentMethod;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.enums.purchasing.PurchaseOrderStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.finance.AccountsPayableErrorCode;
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
import com.aquasuite.ims.service.finance.impl.AccountsPayableServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountsPayableServiceImplTest {

    private static final UUID SUPPLIER_ID = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID PO_ID = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final UUID PO_ITEM_1_ID = UUID.fromString("20000000-0000-4000-8000-000000000003");
    private static final UUID PO_ITEM_2_ID = UUID.fromString("20000000-0000-4000-8000-000000000004");
    private static final UUID PO_ITEM_3_ID = UUID.fromString("20000000-0000-4000-8000-000000000005");
    private static final UUID VARIANT_1_ID = UUID.fromString("20000000-0000-4000-8000-000000000011");
    private static final UUID VARIANT_2_ID = UUID.fromString("20000000-0000-4000-8000-000000000012");
    private static final UUID VARIANT_3_ID = UUID.fromString("20000000-0000-4000-8000-000000000013");
    private static final UUID GRN_1_ID = UUID.fromString("20000000-0000-4000-8000-000000000021");
    private static final UUID GRN_2_ID = UUID.fromString("20000000-0000-4000-8000-000000000022");
    private static final UUID CASH_ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000112");
    private static final UUID ACTOR_ID = UUID.fromString("20000000-0000-4000-8000-000000000099");

    @Mock private SupplierRepository supplierRepository;
    @Mock private SupplierFinanceProfileRepository supplierFinanceProfileRepository;
    @Mock private SupplierInvoiceRepository supplierInvoiceRepository;
    @Mock private SupplierInvoiceGrnLinkRepository supplierInvoiceGrnLinkRepository;
    @Mock private SupplierInvoiceItemRepository supplierInvoiceItemRepository;
    @Mock private PurchaseOrderRepository purchaseOrderRepository;
    @Mock private PurchaseOrderItemRepository purchaseOrderItemRepository;
    @Mock private GoodsReceiptRepository goodsReceiptRepository;
    @Mock private GoodsReceiptItemRepository goodsReceiptItemRepository;
    @Mock private ProductVariantRepository productVariantRepository;
    @Mock private CashAccountRepository cashAccountRepository;
    @Mock private PaymentVoucherRepository paymentVoucherRepository;
    @Mock private SupplierPaymentAllocationRepository supplierPaymentAllocationRepository;

    @Spy private SupplierReconciliationPdfService supplierReconciliationPdfService = new SupplierReconciliationPdfService();

    @InjectMocks
    private AccountsPayableServiceImpl service;

    @Captor private ArgumentCaptor<PaymentVoucher> voucherCaptor;
    @Captor private ArgumentCaptor<List<SupplierPaymentAllocation>> allocationsCaptor;

    private Supplier supplier;
    private SupplierFinanceProfile financeProfile;
    private PurchaseOrder purchaseOrder;
    private ProductVariant variant1;
    private ProductVariant variant2;
    private ProductVariant variant3;
    private CashAccount bankAccount;

    @BeforeEach
    void setUp() {
        supplier = Supplier.builder()
                .supplierId(SUPPLIER_ID)
                .supplierCode("NCC-TOTO")
                .supplierName("Công ty TNHH Thiết bị Vệ sinh TOTO Việt Nam")
                .taxCode("0101234567")
                .phone("02439998888")
                .email("ap@toto.vn")
                .address("KCN Thăng Long, Đông Anh, Hà Nội")
                .status(SupplierStatus.ACTIVE)
                .build();

        financeProfile = SupplierFinanceProfile.builder()
                .supplierId(SUPPLIER_ID)
                .bankName("Vietcombank")
                .bankBranch("Hà Nội")
                .bankAccountNo("001100555666")
                .bankAccountHolder("CONG TY TOTO VIET NAM")
                .defaultPaymentTermDays(30)
                .creditLimit(new BigDecimal("500000000.00"))
                .build();

        purchaseOrder = PurchaseOrder.builder()
                .purchaseOrderId(PO_ID)
                .poCode("PO-202612-001")
                .supplierId(SUPPLIER_ID)
                .status(PurchaseOrderStatus.CONFIRMED)
                .orderDate(LocalDate.of(2026, 12, 1))
                .totalAmount(new BigDecimal("10000000.00"))
                .createdBy(ACTOR_ID)
                .build();

        variant1 = ProductVariant.builder()
                .variantId(VARIANT_1_ID)
                .productId(UUID.randomUUID())
                .sku("TOTO-CW88")
                .variantName("Bồn cầu 1 khối TOTO CW88")
                .unit("Cái")
                .costPrice(new BigDecimal("5000000.00"))
                .status(VariantStatus.ACTIVE)
                .build();

        variant2 = ProductVariant.builder()
                .variantId(VARIANT_2_ID)
                .productId(UUID.randomUUID())
                .sku("TOTO-LT300")
                .variantName("Lavabo đặt bàn TOTO LT300")
                .unit("Cái")
                .costPrice(new BigDecimal("1500000.00"))
                .status(VariantStatus.ACTIVE)
                .build();

        variant3 = ProductVariant.builder()
                .variantId(VARIANT_3_ID)
                .productId(UUID.randomUUID())
                .sku("TOTO-TX115")
                .variantName("Vòi chậu nóng lạnh TOTO TX115")
                .unit("Bộ")
                .costPrice(new BigDecimal("1000000.00"))
                .status(VariantStatus.ACTIVE)
                .build();

        bankAccount = CashAccount.builder()
                .cashAccountId(CASH_ACCOUNT_ID)
                .accountCode("BANK_MAIN")
                .accountName("Vietcombank")
                .accountType(CashAccountType.BANK)
                .status(CashAccountStatus.ACTIVE)
                .currentBalance(new BigDecimal("200000000.00"))
                .build();

        lenient().when(supplierRepository.findById(SUPPLIER_ID)).thenReturn(Optional.of(supplier));
        lenient().when(supplierFinanceProfileRepository.findById(SUPPLIER_ID)).thenReturn(Optional.of(financeProfile));
        lenient().when(purchaseOrderRepository.findById(PO_ID)).thenReturn(Optional.of(purchaseOrder));
        lenient().when(supplierInvoiceRepository.existsActiveDuplicate(any(), any(), any())).thenReturn(false);
        lenient().when(supplierInvoiceRepository.findByPurchaseOrderIdAndStatus(PO_ID, SupplierInvoiceStatus.CONFIRMED))
                .thenReturn(List.of());
        lenient().when(supplierInvoiceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(supplierInvoiceItemRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(supplierInvoiceGrnLinkRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(paymentVoucherRepository.existsByVoucherCode(any())).thenReturn(false);
        lenient().when(paymentVoucherRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(supplierPaymentAllocationRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(supplierPaymentAllocationRepository.findBySupplierInvoiceIdInAndStatus(any(), eq(SupplierAllocationStatus.ACTIVE)))
                .thenReturn(List.of());
        lenient().when(supplierPaymentAllocationRepository.findBySupplierInvoiceIdAndStatus(any(), eq(SupplierAllocationStatus.ACTIVE)))
                .thenReturn(List.of());
    }

    @Test
    @DisplayName("3-Way Matching: Exact match across PO, GRN and Supplier Invoice produces MATCHED")
    void createSupplierInvoice_exactThreeWayMatch_returnsMatched() {
        PurchaseOrderItem poItem = PurchaseOrderItem.builder()
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .purchaseOrder(purchaseOrder)
                .variantId(VARIANT_1_ID)
                .sku("TOTO-CW88")
                .productName("Bồn cầu 1 khối TOTO CW88")
                .unit("Cái")
                .quantityOrdered(new BigDecimal("2.00"))
                .quantityReceived(new BigDecimal("2.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .build();

        GoodsReceipt grn1 = GoodsReceipt.builder()
                .goodsReceiptId(GRN_1_ID)
                .receiptCode("GRN-202612-001")
                .purchaseOrderId(PO_ID)
                .status("CONFIRMED")
                .receiptDate(LocalDate.of(2026, 12, 2))
                .build();

        GoodsReceiptItem grnItem = GoodsReceiptItem.builder()
                .goodsReceiptItemId(UUID.randomUUID())
                .goodsReceiptId(GRN_1_ID)
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantity(new BigDecimal("2.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .lineTotal(new BigDecimal("10000000.00"))
                .build();

        when(goodsReceiptRepository.findByPurchaseOrderId(PO_ID)).thenReturn(List.of(grn1));
        when(goodsReceiptItemRepository.findByGoodsReceiptId(GRN_1_ID)).thenReturn(List.of(grnItem));
        when(purchaseOrderItemRepository.findByPurchaseOrderPurchaseOrderId(PO_ID)).thenReturn(List.of(poItem));
        when(productVariantRepository.findAllById(any())).thenReturn(List.of(variant1));

        CreateSupplierInvoiceRequest request = CreateSupplierInvoiceRequest.builder()
                .supplierId(SUPPLIER_ID)
                .purchaseOrderId(PO_ID)
                .supplierInvoiceNo("0001234")
                .invoiceSymbol("1C26TTT")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .items(List.of(SupplierInvoiceItemRequest.builder()
                        .purchaseOrderItemId(PO_ITEM_1_ID)
                        .variantId(VARIANT_1_ID)
                        .invoicedQty(new BigDecimal("2.00"))
                        .invoicedUnitCost(new BigDecimal("5000000.00"))
                        .vatRate(new BigDecimal("10.00"))
                        .build()))
                .build();

        SupplierInvoiceDetailResponse response = service.createSupplierInvoice(request, ACTOR_ID);

        assertEquals(ThreeWayMatchStatus.MATCHED, response.matchingStatus());
        assertEquals(LocalDate.of(2027, 1, 2), response.dueDate());
        assertEquals(0, new BigDecimal("10000000.00").compareTo(response.goodsSubtotal()));
        assertEquals(0, new BigDecimal("1000000.00").compareTo(response.vatAmount()));
        assertEquals(0, new BigDecimal("11000000.00").compareTo(response.totalAmount()));
        assertEquals(1, response.items().size());
        assertEquals(LineMatchStatus.MATCHED, response.items().getFirst().lineMatchStatus());
        assertEquals(List.of("GRN-202612-001"), response.linkedGrnCodes());
    }

    @Test
    @DisplayName("3-Way Matching: Partial GRN & partial invoice returns PARTIALLY_MATCHED")
    void createSupplierInvoice_partialGrnAndInvoice_returnsPartiallyMatched() {
        PurchaseOrderItem poItem = PurchaseOrderItem.builder()
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .purchaseOrder(purchaseOrder)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantityOrdered(new BigDecimal("10.00"))
                .quantityReceived(new BigDecimal("6.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .build();

        GoodsReceipt grn1 = GoodsReceipt.builder()
                .goodsReceiptId(GRN_1_ID)
                .receiptCode("GRN-202612-001")
                .purchaseOrderId(PO_ID)
                .status("CONFIRMED")
                .build();

        GoodsReceiptItem grnItem = GoodsReceiptItem.builder()
                .goodsReceiptItemId(UUID.randomUUID())
                .goodsReceiptId(GRN_1_ID)
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantity(new BigDecimal("6.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .lineTotal(new BigDecimal("30000000.00"))
                .build();

        when(goodsReceiptRepository.findByPurchaseOrderId(PO_ID)).thenReturn(List.of(grn1));
        when(goodsReceiptItemRepository.findByGoodsReceiptId(GRN_1_ID)).thenReturn(List.of(grnItem));
        when(purchaseOrderItemRepository.findByPurchaseOrderPurchaseOrderId(PO_ID)).thenReturn(List.of(poItem));
        when(productVariantRepository.findAllById(any())).thenReturn(List.of(variant1));

        CreateSupplierInvoiceRequest request = CreateSupplierInvoiceRequest.builder()
                .supplierId(SUPPLIER_ID)
                .purchaseOrderId(PO_ID)
                .supplierInvoiceNo("0001235")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .items(List.of(SupplierInvoiceItemRequest.builder()
                        .variantId(VARIANT_1_ID)
                        .invoicedQty(new BigDecimal("6.00"))
                        .invoicedUnitCost(new BigDecimal("5000000.00"))
                        .build()))
                .build();

        SupplierInvoiceDetailResponse response = service.createSupplierInvoice(request, ACTOR_ID);

        assertEquals(ThreeWayMatchStatus.PARTIALLY_MATCHED, response.matchingStatus());
        assertEquals(LineMatchStatus.MATCHED, response.items().getFirst().lineMatchStatus());
    }

    @Test
    @DisplayName("3-Way Matching: Unit price variance returns MISMATCHED and PRICE_MISMATCH")
    void createSupplierInvoice_priceVariance_returnsPriceMismatch() {
        PurchaseOrderItem poItem = PurchaseOrderItem.builder()
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .purchaseOrder(purchaseOrder)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantityOrdered(new BigDecimal("5.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .build();

        GoodsReceipt grn1 = GoodsReceipt.builder()
                .goodsReceiptId(GRN_1_ID)
                .receiptCode("GRN-202612-001")
                .purchaseOrderId(PO_ID)
                .status("CONFIRMED")
                .build();

        GoodsReceiptItem grnItem = GoodsReceiptItem.builder()
                .goodsReceiptItemId(UUID.randomUUID())
                .goodsReceiptId(GRN_1_ID)
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantity(new BigDecimal("5.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .lineTotal(new BigDecimal("25000000.00"))
                .build();

        when(goodsReceiptRepository.findByPurchaseOrderId(PO_ID)).thenReturn(List.of(grn1));
        when(goodsReceiptItemRepository.findByGoodsReceiptId(GRN_1_ID)).thenReturn(List.of(grnItem));
        when(purchaseOrderItemRepository.findByPurchaseOrderPurchaseOrderId(PO_ID)).thenReturn(List.of(poItem));
        when(productVariantRepository.findAllById(any())).thenReturn(List.of(variant1));

        CreateSupplierInvoiceRequest request = CreateSupplierInvoiceRequest.builder()
                .supplierId(SUPPLIER_ID)
                .purchaseOrderId(PO_ID)
                .supplierInvoiceNo("0001236")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .items(List.of(SupplierInvoiceItemRequest.builder()
                        .variantId(VARIANT_1_ID)
                        .invoicedQty(new BigDecimal("5.00"))
                        .invoicedUnitCost(new BigDecimal("5250000.00"))
                        .build()))
                .build();

        SupplierInvoiceDetailResponse response = service.createSupplierInvoice(request, ACTOR_ID);

        assertEquals(ThreeWayMatchStatus.MISMATCHED, response.matchingStatus());
        assertEquals(LineMatchStatus.PRICE_MISMATCH, response.items().getFirst().lineMatchStatus());
    }

    @Test
    @DisplayName("3-Way Matching: Invoiced quantity exceeding confirmed GRN returns MISMATCHED and QTY_MISMATCH, then re-evaluates to MATCHED after second GRN")
    void createSupplierInvoice_qtyExceedingGrn_thenReEvaluateAfterSecondGrn() {
        PurchaseOrderItem poItem = PurchaseOrderItem.builder()
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .purchaseOrder(purchaseOrder)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantityOrdered(new BigDecimal("10.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .build();

        GoodsReceipt grn1 = GoodsReceipt.builder()
                .goodsReceiptId(GRN_1_ID)
                .receiptCode("GRN-202612-001")
                .purchaseOrderId(PO_ID)
                .status("CONFIRMED")
                .build();

        GoodsReceiptItem grn1Item = GoodsReceiptItem.builder()
                .goodsReceiptItemId(UUID.randomUUID())
                .goodsReceiptId(GRN_1_ID)
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantity(new BigDecimal("6.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .lineTotal(new BigDecimal("30000000.00"))
                .build();

        when(goodsReceiptRepository.findByPurchaseOrderId(PO_ID)).thenReturn(List.of(grn1));
        when(goodsReceiptItemRepository.findByGoodsReceiptId(GRN_1_ID)).thenReturn(List.of(grn1Item));
        when(purchaseOrderItemRepository.findByPurchaseOrderPurchaseOrderId(PO_ID)).thenReturn(List.of(poItem));
        when(productVariantRepository.findAllById(any())).thenReturn(List.of(variant1));

        CreateSupplierInvoiceRequest request = CreateSupplierInvoiceRequest.builder()
                .supplierId(SUPPLIER_ID)
                .purchaseOrderId(PO_ID)
                .supplierInvoiceNo("0001237")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .items(List.of(SupplierInvoiceItemRequest.builder()
                        .variantId(VARIANT_1_ID)
                        .invoicedQty(new BigDecimal("10.00"))
                        .invoicedUnitCost(new BigDecimal("5000000.00"))
                        .build()))
                .build();

        SupplierInvoiceDetailResponse initial = service.createSupplierInvoice(request, ACTOR_ID);

        assertEquals(ThreeWayMatchStatus.MISMATCHED, initial.matchingStatus());
        assertEquals(LineMatchStatus.QTY_MISMATCH, initial.items().getFirst().lineMatchStatus());

        // Now GRN-2 arrives for remaining 4 units -> re-evaluate matching
        GoodsReceipt grn2 = GoodsReceipt.builder()
                .goodsReceiptId(GRN_2_ID)
                .receiptCode("GRN-202612-002")
                .purchaseOrderId(PO_ID)
                .status("CONFIRMED")
                .build();
        GoodsReceiptItem grn2Item = GoodsReceiptItem.builder()
                .goodsReceiptItemId(UUID.randomUUID())
                .goodsReceiptId(GRN_2_ID)
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .variantId(VARIANT_1_ID)
                .unit("Cái")
                .quantity(new BigDecimal("4.00"))
                .unitCost(new BigDecimal("5000000.00"))
                .lineTotal(new BigDecimal("20000000.00"))
                .build();

        SupplierInvoice existingInvoice = SupplierInvoice.builder()
                .supplierInvoiceId(initial.supplierInvoiceId())
                .systemInvoiceCode(initial.systemInvoiceCode())
                .supplierId(SUPPLIER_ID)
                .purchaseOrderId(PO_ID)
                .supplierInvoiceNo("0001237")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .dueDate(LocalDate.of(2027, 1, 2))
                .matchingStatus(ThreeWayMatchStatus.MISMATCHED)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .totalAmount(initial.totalAmount())
                .createdBy(ACTOR_ID)
                .build();

        SupplierInvoiceItem existingItem = SupplierInvoiceItem.builder()
                .supplierInvoiceItemId(initial.items().getFirst().supplierInvoiceItemId())
                .supplierInvoiceId(initial.supplierInvoiceId())
                .purchaseOrderItemId(PO_ITEM_1_ID)
                .variantId(VARIANT_1_ID)
                .sku("TOTO-CW88")
                .itemName("Bồn cầu 1 khối TOTO CW88")
                .unit("Cái")
                .invoicedQty(new BigDecimal("10.00"))
                .invoicedUnitCost(new BigDecimal("5000000.00"))
                .lineTotal(new BigDecimal("50000000.00"))
                .lineMatchStatus(LineMatchStatus.QTY_MISMATCH)
                .build();

        when(supplierInvoiceRepository.findByIdForUpdate(initial.supplierInvoiceId()))
                .thenReturn(Optional.of(existingInvoice));
        when(supplierInvoiceItemRepository.findBySupplierInvoiceId(initial.supplierInvoiceId()))
                .thenReturn(List.of(existingItem));
        when(supplierInvoiceGrnLinkRepository.findBySupplierInvoiceId(initial.supplierInvoiceId()))
                .thenReturn(List.of());
        when(goodsReceiptRepository.findByPurchaseOrderId(PO_ID)).thenReturn(List.of(grn1, grn2));
        when(goodsReceiptItemRepository.findByGoodsReceiptId(GRN_2_ID)).thenReturn(List.of(grn2Item));

        SupplierInvoiceDetailResponse reEvaluated = service.reEvaluateMatching(initial.supplierInvoiceId(), ACTOR_ID);

        assertEquals(ThreeWayMatchStatus.MATCHED, reEvaluated.matchingStatus());
        assertEquals(LineMatchStatus.MATCHED, reEvaluated.items().getFirst().lineMatchStatus());
        assertEquals(2, reEvaluated.linkedGrnCodes().size());
    }

    @Test
    @DisplayName("Duplicate supplier invoice number + symbol is blocked with DUPLICATE_SUPPLIER_INVOICE")
    void createSupplierInvoice_duplicateInvoiceNumber_throwsConflict() {
        when(supplierInvoiceRepository.existsActiveDuplicate(SUPPLIER_ID, "0001234", "1C26TTT"))
                .thenReturn(true);

        CreateSupplierInvoiceRequest request = CreateSupplierInvoiceRequest.builder()
                .supplierId(SUPPLIER_ID)
                .supplierInvoiceNo(" 0001234 ")
                .invoiceSymbol(" 1C26TTT ")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .items(List.of(SupplierInvoiceItemRequest.builder()
                        .variantId(VARIANT_1_ID)
                        .invoicedQty(BigDecimal.ONE)
                        .invoicedUnitCost(new BigDecimal("1000000.00"))
                        .build()))
                .build();

        AppException ex = assertThrows(AppException.class, () -> service.createSupplierInvoice(request, ACTOR_ID));
        assertEquals(AccountsPayableErrorCode.DUPLICATE_SUPPLIER_INVOICE, ex.getErrorCode());
    }

    @Test
    @DisplayName("Landed cost proportional allocation sums 100% accurately without penny drift")
    void createSupplierInvoice_landedCostAllocation_sumsWithoutPennyDrift() {
        PurchaseOrderItem po1 = PurchaseOrderItem.builder()
                .purchaseOrderItemId(PO_ITEM_1_ID).purchaseOrder(purchaseOrder)
                .variantId(VARIANT_1_ID).unit("Cái")
                .quantityOrdered(BigDecimal.ONE).unitCost(new BigDecimal("100.00")).build();
        PurchaseOrderItem po2 = PurchaseOrderItem.builder()
                .purchaseOrderItemId(PO_ITEM_2_ID).purchaseOrder(purchaseOrder)
                .variantId(VARIANT_2_ID).unit("Cái")
                .quantityOrdered(BigDecimal.ONE).unitCost(new BigDecimal("100.00")).build();
        PurchaseOrderItem po3 = PurchaseOrderItem.builder()
                .purchaseOrderItemId(PO_ITEM_3_ID).purchaseOrder(purchaseOrder)
                .variantId(VARIANT_3_ID).unit("Bộ")
                .quantityOrdered(BigDecimal.ONE).unitCost(new BigDecimal("100.00")).build();

        GoodsReceipt grn1 = GoodsReceipt.builder()
                .goodsReceiptId(GRN_1_ID).receiptCode("GRN-202612-001")
                .purchaseOrderId(PO_ID).status("CONFIRMED").build();

        when(goodsReceiptRepository.findByPurchaseOrderId(PO_ID)).thenReturn(List.of(grn1));
        when(goodsReceiptItemRepository.findByGoodsReceiptId(GRN_1_ID)).thenReturn(List.of(
                GoodsReceiptItem.builder().goodsReceiptItemId(UUID.randomUUID()).goodsReceiptId(GRN_1_ID)
                        .purchaseOrderItemId(PO_ITEM_1_ID).variantId(VARIANT_1_ID).unit("Cái")
                        .quantity(BigDecimal.ONE).unitCost(new BigDecimal("100.00")).lineTotal(new BigDecimal("100.00")).build(),
                GoodsReceiptItem.builder().goodsReceiptItemId(UUID.randomUUID()).goodsReceiptId(GRN_1_ID)
                        .purchaseOrderItemId(PO_ITEM_2_ID).variantId(VARIANT_2_ID).unit("Cái")
                        .quantity(BigDecimal.ONE).unitCost(new BigDecimal("100.00")).lineTotal(new BigDecimal("100.00")).build(),
                GoodsReceiptItem.builder().goodsReceiptItemId(UUID.randomUUID()).goodsReceiptId(GRN_1_ID)
                        .purchaseOrderItemId(PO_ITEM_3_ID).variantId(VARIANT_3_ID).unit("Bộ")
                        .quantity(BigDecimal.ONE).unitCost(new BigDecimal("100.00")).lineTotal(new BigDecimal("100.00")).build()
        ));
        when(purchaseOrderItemRepository.findByPurchaseOrderPurchaseOrderId(PO_ID)).thenReturn(List.of(po1, po2, po3));
        when(productVariantRepository.findAllById(any())).thenReturn(List.of(variant1, variant2, variant3));

        CreateSupplierInvoiceRequest request = CreateSupplierInvoiceRequest.builder()
                .supplierId(SUPPLIER_ID)
                .purchaseOrderId(PO_ID)
                .supplierInvoiceNo("0001238")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .landedCostAmount(new BigDecimal("100.00"))
                .items(List.of(
                        SupplierInvoiceItemRequest.builder().variantId(VARIANT_1_ID)
                                .invoicedQty(BigDecimal.ONE).invoicedUnitCost(new BigDecimal("100.00")).build(),
                        SupplierInvoiceItemRequest.builder().variantId(VARIANT_2_ID)
                                .invoicedQty(BigDecimal.ONE).invoicedUnitCost(new BigDecimal("100.00")).build(),
                        SupplierInvoiceItemRequest.builder().variantId(VARIANT_3_ID)
                                .invoicedQty(BigDecimal.ONE).invoicedUnitCost(new BigDecimal("100.00")).build()
                ))
                .build();

        SupplierInvoiceDetailResponse response = service.createSupplierInvoice(request, ACTOR_ID);

        assertEquals(3, response.items().size());
        assertEquals(new BigDecimal("33.33"), response.items().get(0).allocatedLandedCost());
        assertEquals(new BigDecimal("33.33"), response.items().get(1).allocatedLandedCost());
        assertEquals(new BigDecimal("33.34"), response.items().get(2).allocatedLandedCost());

        BigDecimal sumAllocated = response.items().stream()
                .map(i -> i.allocatedLandedCost())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("100.00"), sumAllocated);
        assertEquals(new BigDecimal("400.00"), response.totalAmount());
    }

    @Test
    @DisplayName("proposePaymentVoucher blocks MISMATCHED invoice and succeeds after approveDiscrepancy")
    void proposePaymentVoucher_mismatchedInvoiceBlocked_thenSucceedsAfterDiscrepancyApproval() {
        UUID invoiceId = UUID.randomUUID();
        SupplierInvoice mismatchedInvoice = SupplierInvoice.builder()
                .supplierInvoiceId(invoiceId)
                .systemInvoiceCode("SINV-202612-AA11")
                .supplierId(SUPPLIER_ID)
                .supplierInvoiceNo("INV-MISMATCH")
                .invoiceDate(LocalDate.of(2026, 12, 1))
                .dueDate(LocalDate.of(2026, 12, 31))
                .totalAmount(new BigDecimal("25000000.00"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.MISMATCHED)
                .discrepancyApproved(false)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .createdBy(ACTOR_ID)
                .build();

        when(cashAccountRepository.findById(CASH_ACCOUNT_ID)).thenReturn(Optional.of(bankAccount));
        when(supplierInvoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(mismatchedInvoice));

        ProposeSupplierPaymentVoucherRequest proposeRequest = ProposeSupplierPaymentVoucherRequest.builder()
                .supplierId(SUPPLIER_ID)
                .cashAccountId(CASH_ACCOUNT_ID)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .allocationMode("SPECIFIC")
                .specificLines(List.of(ProposedInvoicePaymentLineRequest.builder()
                        .supplierInvoiceId(invoiceId)
                        .allocatedAmount(new BigDecimal("25000000.00"))
                        .build()))
                .submitImmediately(true)
                .build();

        AppException blockedEx = assertThrows(
                AppException.class,
                () -> service.proposePaymentVoucher(proposeRequest, ACTOR_ID));
        assertEquals(AccountsPayableErrorCode.PAYMENT_BLOCKED_BY_THREE_WAY_MISMATCH, blockedEx.getErrorCode());

        // Owner approves discrepancy
        when(supplierInvoiceGrnLinkRepository.findBySupplierInvoiceId(invoiceId)).thenReturn(List.of());
        when(supplierInvoiceItemRepository.findBySupplierInvoiceId(invoiceId)).thenReturn(List.of());

        SupplierInvoiceDetailResponse approved = service.approveDiscrepancy(
                invoiceId,
                new ApproveSupplierDiscrepancyRequest("Nhà cung cấp đã xác nhận bù trừ chênh lệch giá trên hợp đồng khung"),
                ACTOR_ID);

        assertTrue(approved.discrepancyApproved());
        assertNotNull(approved.discrepancyApprovedAt());

        // Now payment proposal succeeds
        ProposedPaymentVoucherResponse voucherResponse = service.proposePaymentVoucher(proposeRequest, ACTOR_ID);

        assertTrue(voucherResponse.voucherCode().startsWith("DNTT-"));
        assertEquals(PaymentVoucherStatus.PENDING_APPROVAL, voucherResponse.status());
        assertEquals(0, new BigDecimal("25000000.00").compareTo(voucherResponse.amount()));
        assertTrue(voucherResponse.requiresOwnerApproval());
        assertEquals(1, voucherResponse.allocatedInvoiceCount());

        verify(paymentVoucherRepository).save(voucherCaptor.capture());
        PaymentVoucher savedVoucher = voucherCaptor.getValue();
        assertEquals(PaymentVoucherCategory.SUPPLIER_PAYMENT, savedVoucher.getVoucherCategory());
        assertEquals(PayeeType.SUPPLIER, savedVoucher.getPayeeType());
        assertEquals("331", savedVoucher.getDebitAccount());
        assertEquals("112", savedVoucher.getCreditAccount());
        assertFalse(Boolean.TRUE.equals(savedVoucher.getIsPnlCounted()));
        assertEquals("001100555666", savedVoucher.getRecipientBankAccount());
    }

    @Test
    @DisplayName("proposePaymentVoucher FIFO allocates across multiple invoices skipping mismatched ones")
    void proposePaymentVoucher_fifoAllocationAcrossMultipleInvoices() {
        UUID inv1Id = UUID.randomUUID();
        UUID inv2Id = UUID.randomUUID();
        UUID invMismatchedId = UUID.randomUUID();

        SupplierInvoice inv1 = SupplierInvoice.builder()
                .supplierInvoiceId(inv1Id)
                .systemInvoiceCode("SINV-202612-0001")
                .supplierId(SUPPLIER_ID)
                .supplierInvoiceNo("HD-001")
                .invoiceDate(LocalDate.of(2026, 11, 1))
                .dueDate(LocalDate.of(2026, 12, 1))
                .totalAmount(new BigDecimal("10000000.00"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.MATCHED)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .build();

        SupplierInvoice invMismatched = SupplierInvoice.builder()
                .supplierInvoiceId(invMismatchedId)
                .systemInvoiceCode("SINV-202612-0002")
                .supplierId(SUPPLIER_ID)
                .supplierInvoiceNo("HD-002")
                .invoiceDate(LocalDate.of(2026, 11, 5))
                .dueDate(LocalDate.of(2026, 12, 5))
                .totalAmount(new BigDecimal("8000000.00"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.MISMATCHED)
                .discrepancyApproved(false)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .build();

        SupplierInvoice inv2 = SupplierInvoice.builder()
                .supplierInvoiceId(inv2Id)
                .systemInvoiceCode("SINV-202612-0003")
                .supplierId(SUPPLIER_ID)
                .supplierInvoiceNo("HD-003")
                .invoiceDate(LocalDate.of(2026, 11, 10))
                .dueDate(LocalDate.of(2026, 12, 10))
                .totalAmount(new BigDecimal("12000000.00"))
                .paidAmount(BigDecimal.ZERO)
                .matchingStatus(ThreeWayMatchStatus.PARTIALLY_MATCHED)
                .paymentStatus(SupplierInvoicePaymentStatus.UNPAID)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .build();

        when(cashAccountRepository.findById(CASH_ACCOUNT_ID)).thenReturn(Optional.of(bankAccount));
        when(supplierInvoiceRepository.findUnpaidBySupplierForFifo(SUPPLIER_ID))
                .thenReturn(List.of(inv1, invMismatched, inv2));

        ProposeSupplierPaymentVoucherRequest request = ProposeSupplierPaymentVoucherRequest.builder()
                .supplierId(SUPPLIER_ID)
                .cashAccountId(CASH_ACCOUNT_ID)
                .paymentMethod(VoucherPaymentMethod.CASH)
                .allocationMode("FIFO")
                .totalPayAmount(new BigDecimal("15000000.00"))
                .totalDiscountAmount(new BigDecimal("500000.00"))
                .submitImmediately(false)
                .build();

        ProposedPaymentVoucherResponse response = service.proposePaymentVoucher(request, ACTOR_ID);

        assertEquals(PaymentVoucherStatus.DRAFT, response.status());
        assertFalse(response.requiresOwnerApproval());
        assertEquals(2, response.allocatedInvoiceCount());
        assertEquals(0, new BigDecimal("15000000.00").compareTo(response.amount()));
        assertEquals(0, new BigDecimal("500000.00").compareTo(response.discountAmount()));

        verify(paymentVoucherRepository).save(voucherCaptor.capture());
        assertEquals("111", voucherCaptor.getValue().getCreditAccount());

        verify(supplierPaymentAllocationRepository).saveAll(allocationsCaptor.capture());
        List<SupplierPaymentAllocation> savedAllocs = allocationsCaptor.getValue();
        assertEquals(2, savedAllocs.size());
        assertEquals(inv1Id, savedAllocs.get(0).getSupplierInvoiceId());
        assertEquals(0, new BigDecimal("10000000.00").compareTo(savedAllocs.get(0).getAllocatedAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(savedAllocs.get(0).getDiscountAmount()));

        assertEquals(inv2Id, savedAllocs.get(1).getSupplierInvoiceId());
        assertEquals(0, new BigDecimal("5000000.00").compareTo(savedAllocs.get(1).getAllocatedAmount()));
        assertEquals(0, new BigDecimal("500000.00").compareTo(savedAllocs.get(1).getDiscountAmount()));
    }

    @Test
    @DisplayName("exportReconciliationMinutesPdf generates valid Vietnamese AP reconciliation PDF")
    void exportReconciliationMinutesPdf_generatesValidPdf() {
        SupplierInvoice openingInv = SupplierInvoice.builder()
                .supplierInvoiceId(UUID.randomUUID())
                .systemInvoiceCode("SINV-202611-0001")
                .supplierId(SUPPLIER_ID)
                .supplierInvoiceNo("HD-100")
                .invoiceDate(LocalDate.of(2026, 11, 15))
                .dueDate(LocalDate.of(2026, 12, 15))
                .totalAmount(new BigDecimal("20000000.00"))
                .paidAmount(BigDecimal.ZERO)
                .status(SupplierInvoiceStatus.CONFIRMED)
                .build();

        SupplierInvoice periodInv = SupplierInvoice.builder()
                .supplierInvoiceId(UUID.randomUUID())
                .systemInvoiceCode("SINV-202612-0002")
                .supplierId(SUPPLIER_ID)
                .supplierInvoiceNo("HD-200")
                .invoiceSymbol("1C26TTT")
                .invoiceDate(LocalDate.of(2026, 12, 3))
                .dueDate(LocalDate.of(2027, 1, 2))
                .totalAmount(new BigDecimal("15000000.00"))
                .paidAmount(new BigDecimal("5000000.00"))
                .status(SupplierInvoiceStatus.CONFIRMED)
                .build();

        UUID voucherId = UUID.randomUUID();
        PaymentVoucher paidVoucher = PaymentVoucher.builder()
                .voucherId(voucherId)
                .voucherCode("DNTT-202612-9A1B")
                .voucherCategory(PaymentVoucherCategory.SUPPLIER_PAYMENT)
                .payeeType(PayeeType.SUPPLIER)
                .supplierId(SUPPLIER_ID)
                .paymentMethod(VoucherPaymentMethod.BANK_TRANSFER)
                .voucherDate(LocalDate.of(2026, 12, 5))
                .amount(new BigDecimal("5000000.00"))
                .paymentDiscountAmount(BigDecimal.ZERO)
                .reason("Thanh toán đợt 1 hóa đơn HD-200")
                .status(PaymentVoucherStatus.PAID)
                .build();

        when(supplierInvoiceRepository.findBySupplierIdAndStatusOrderByInvoiceDateAsc(
                SUPPLIER_ID, SupplierInvoiceStatus.CONFIRMED))
                .thenReturn(List.of(openingInv, periodInv));
        when(paymentVoucherRepository.findBySupplierIdAndStatusOrderByVoucherDateAscCreatedAtAsc(
                SUPPLIER_ID, PaymentVoucherStatus.PAID))
                .thenReturn(List.of(paidVoucher));
        when(supplierPaymentAllocationRepository.findByVoucherIdInAndStatus(
                List.of(voucherId), SupplierAllocationStatus.ACTIVE))
                .thenReturn(List.of(SupplierPaymentAllocation.builder()
                        .allocationId(UUID.randomUUID())
                        .voucherId(voucherId)
                        .supplierInvoiceId(periodInv.getSupplierInvoiceId())
                        .allocatedAmount(new BigDecimal("5000000.00"))
                        .discountAmount(BigDecimal.ZERO)
                        .status(SupplierAllocationStatus.ACTIVE)
                        .build()));

        StatementDocument doc = service.exportReconciliationMinutesPdf(
                SUPPLIER_ID,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31));

        assertEquals("bien-ban-doi-chieu-cong-no-ncc-NCC-TOTO.pdf", doc.fileName());
        assertTrue(doc.bytes().length > 1_000);
        assertTrue(new String(doc.bytes(), 0, 4, StandardCharsets.US_ASCII).startsWith("%PDF"));
    }
}
