package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.dto.catalog.response.CatalogProductSummaryDto;
import com.aquasuite.ims.dto.purchasing.request.CreateSupplierRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierRequest;
import com.aquasuite.ims.dto.purchasing.request.UpdateSupplierStatusRequest;
import com.aquasuite.ims.dto.purchasing.request.UpsertSupplierProductRequest;
import com.aquasuite.ims.dto.purchasing.response.SupplierDeactivationCheckResponse;
import com.aquasuite.ims.dto.purchasing.response.SupplierDetailResponse;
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
import com.aquasuite.ims.service.purchasing.impl.SupplierServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SupplierServiceImplTest {

    @Mock private SupplierRepository supplierRepository;
    @Mock private SupplierProductRepository supplierProductRepository;
    @Mock private PurchaseOrderRepository purchaseOrderRepository;
    @Mock private CatalogLookupService catalogApi;
    @Mock private IamQueryService iamApi;

    @InjectMocks
    private SupplierServiceImpl supplierService;

    private UUID supplierId;
    private UUID productId;
    private UUID actorId;
    private Supplier activeSupplier;

    @BeforeEach
    void setUp() {
        supplierId = UUID.randomUUID();
        productId = UUID.randomUUID();
        actorId = UUID.randomUUID();

        activeSupplier = Supplier.builder()
                .supplierId(supplierId)
                .supplierCode("SUP-TOTO-01")
                .supplierName("TOTO Vietnam")
                .contactName("Nguyen Van A")
                .phone("02437714354")
                .email("sales@toto.vn")
                .address("Ha Noi")
                .taxCode("0101234567")
                .status(SupplierStatus.ACTIVE)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    @Test
    void createSupplierNormalizesCodeAndSetsActive() {
        when(supplierRepository.existsBySupplierCodeIgnoreCase("SUP-NEW-01")).thenReturn(false);
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> {
            Supplier s = inv.getArgument(0);
            s.setSupplierId(supplierId);
            s.setCreatedAt(Instant.now());
            s.setUpdatedAt(Instant.now());
            return s;
        });
        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(List.of());
        when(catalogApi.getProductSummaries(List.of())).thenReturn(Map.of());
        when(purchaseOrderRepository.findBySupplierId(supplierId)).thenReturn(List.of());

        SupplierDetailResponse res = supplierService.createSupplier(new CreateSupplierRequest(
                " sup-new-01 ", "  New Supplier  ", " Contact ", "0901234567",
                "a@b.com", "Addr", "0109998887"));

        assertEquals("SUP-NEW-01", res.supplierCode());
        assertEquals("New Supplier", res.supplierName());
        assertEquals(SupplierStatus.ACTIVE, res.status());
    }

    @Test
    void createSupplierThrowsConflictWhenCodeExists() {
        when(supplierRepository.existsBySupplierCodeIgnoreCase("SUP-TOTO-01")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> supplierService.createSupplier(
                new CreateSupplierRequest("sup-toto-01", "Dup", null, null, null, null, null)));

        assertEquals(PurchasingErrorCode.SUPPLIER_CODE_EXISTS, ex.getErrorCode());
        verify(supplierRepository, never()).save(any());
    }

    @Test
    void updateSupplierUpdatesMutableFields() {
        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));
        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(List.of());
        when(catalogApi.getProductSummaries(List.of())).thenReturn(Map.of());
        when(purchaseOrderRepository.findBySupplierId(supplierId)).thenReturn(List.of());

        SupplierDetailResponse res = supplierService.updateSupplier(supplierId, new UpdateSupplierRequest(
                "TOTO Updated", "Tran B", "0999888777", "new@toto.vn", "HCM", "0100000001"));

        assertEquals("TOTO Updated", res.supplierName());
        assertEquals("Tran B", res.contactName());
        assertEquals("HCM", res.address());
    }

    @Test
    void deactivateBlockedWhenActivePoExists() {
        PurchaseOrder confirmedPo = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-202612-0001")
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.CONFIRMED)
                .orderDate(LocalDate.now())
                .build();

        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(purchaseOrderRepository.findBySupplierId(supplierId)).thenReturn(List.of(confirmedPo));

        SupplierDeactivationCheckResponse check = supplierService.checkDeactivation(supplierId);
        assertFalse(check.canDeactivate());
        assertFalse(check.requiresDraftConfirmation());
        assertEquals(1, check.activePos().size());

        AppException ex = assertThrows(AppException.class, () -> supplierService.updateSupplierStatus(
                supplierId, new UpdateSupplierStatusRequest(SupplierStatus.INACTIVE, true)));

        assertEquals(PurchasingErrorCode.SUPPLIER_HAS_ACTIVE_POS, ex.getErrorCode());
        verify(supplierRepository, never()).save(any());
    }

    @Test
    void deactivateRequiresConfirmationWhenDraftPoExists() {
        PurchaseOrder draftPo = PurchaseOrder.builder()
                .purchaseOrderId(UUID.randomUUID())
                .poCode("PO-202612-0002")
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(LocalDate.now())
                .build();

        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(purchaseOrderRepository.findBySupplierId(supplierId)).thenReturn(List.of(draftPo));

        SupplierDeactivationCheckResponse check = supplierService.checkDeactivation(supplierId);
        assertTrue(check.canDeactivate());
        assertTrue(check.requiresDraftConfirmation());
        assertEquals(1, check.draftPos().size());

        AppException ex = assertThrows(AppException.class, () -> supplierService.updateSupplierStatus(
                supplierId, new UpdateSupplierStatusRequest(SupplierStatus.INACTIVE, false)));

        assertEquals(PurchasingErrorCode.SUPPLIER_HAS_DRAFT_POS_CONFIRM_REQUIRED, ex.getErrorCode());
        verify(supplierRepository, never()).save(any());
    }

    @Test
    void deactivateCancelsDraftPosAndSetsInactiveWhenConfirmed() {
        UUID draftPoId = UUID.randomUUID();
        PurchaseOrder draftPo = PurchaseOrder.builder()
                .purchaseOrderId(draftPoId)
                .poCode("PO-202612-0002")
                .supplierId(supplierId)
                .status(PurchaseOrderStatus.DRAFT)
                .orderDate(LocalDate.now())
                .build();

        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(purchaseOrderRepository.findBySupplierId(supplierId)).thenReturn(List.of(draftPo));
        when(iamApi.getCurrentUserId()).thenReturn(actorId);
        when(purchaseOrderRepository.findByIdForUpdate(draftPoId)).thenReturn(Optional.of(draftPo));
        when(supplierRepository.save(any(Supplier.class))).thenAnswer(inv -> inv.getArgument(0));
        when(supplierProductRepository.findByIdSupplierId(supplierId)).thenReturn(List.of());
        when(catalogApi.getProductSummaries(List.of())).thenReturn(Map.of());

        SupplierDetailResponse res = supplierService.updateSupplierStatus(
                supplierId, new UpdateSupplierStatusRequest(SupplierStatus.INACTIVE, true));

        assertEquals(SupplierStatus.INACTIVE, res.status());
        assertEquals(PurchaseOrderStatus.CANCELLED, draftPo.getStatus());
        assertEquals(actorId, draftPo.getCancelledBy());
        assertNotNull(draftPo.getCancelReason());
        verify(purchaseOrderRepository).saveAll(List.of(draftPo));
    }

    @Test
    void upsertAndRemoveSupplierProductSucceeds() {
        CatalogProductSummaryDto productDto = CatalogProductSummaryDto.builder()
                .productId(productId)
                .productCode("PRD-01")
                .productName("Sen tam")
                .productType("NORMAL")
                .status("ACTIVE")
                .build();
        SupplierProductId spId = SupplierProductId.builder()
                .supplierId(supplierId)
                .productId(productId)
                .build();

        when(supplierRepository.findById(supplierId)).thenReturn(Optional.of(activeSupplier));
        when(catalogApi.getProductSummary(productId)).thenReturn(Optional.of(productDto));
        when(supplierProductRepository.findById(spId)).thenReturn(Optional.empty());
        when(supplierProductRepository.save(any(SupplierProduct.class))).thenAnswer(inv -> inv.getArgument(0));

        SupplierProductResponse res = supplierService.upsertSupplierProduct(
                supplierId, new UpsertSupplierProductRequest(productId, "NCC-SEN-01", new BigDecimal("1500000.00")));

        assertEquals("PRD-01", res.productCode());
        assertEquals("NCC-SEN-01", res.supplierSku());
        assertEquals(new BigDecimal("1500000.00"), res.lastSupplyPrice());

        SupplierProduct stored = SupplierProduct.builder().id(spId).build();
        when(supplierProductRepository.findByIdSupplierIdAndIdProductId(supplierId, productId))
                .thenReturn(Optional.of(stored));

        supplierService.removeSupplierProduct(supplierId, productId);
        verify(supplierProductRepository).delete(stored);
    }
}
