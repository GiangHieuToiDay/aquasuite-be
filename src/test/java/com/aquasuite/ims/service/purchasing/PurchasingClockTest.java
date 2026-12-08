package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.config.purchasing.PurchasingClockConfig;
import com.aquasuite.ims.entity.purchasing.SupplierQuotation;
import com.aquasuite.ims.enums.purchasing.SupplierQuotationStatus;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import com.aquasuite.ims.repository.purchasing.QuotationRequestRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationAttachmentRepository;
import com.aquasuite.ims.repository.purchasing.SupplierQuotationRepository;
import com.aquasuite.ims.repository.purchasing.SupplierVariantMappingRepository;
import com.aquasuite.ims.service.catalog.CatalogLookupService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.purchasing.helper.PoCodeGenerator;
import com.aquasuite.ims.service.purchasing.helper.SqCodeGenerator;
import com.aquasuite.ims.service.purchasing.impl.SupplierQuotationServiceImpl;
import com.aquasuite.ims.integration.storage.PrivateObjectStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PurchasingClockTest {

    @Test
    @DisplayName("00:30 giờ VN (17:30 UTC ngày hôm trước) vẫn tính đúng sang ngày mới Asia/Ho_Chi_Minh")
    void vietnamMidnightCrossesDateCorrectly() {
        // 2026-11-30T17:30:00Z = 2026-12-01 00:30:00 +07:00 (cùng tháng 202612 ở VN, 202611 ở UTC)
        Instant instantAtVnMidnight = Instant.parse("2026-11-30T17:30:00Z");
        Clock utcClock = Clock.fixed(instantAtVnMidnight, ZoneOffset.UTC);
        Clock vnClock = Clock.fixed(instantAtVnMidnight, PurchasingClockConfig.STORE_ZONE);

        assertEquals(LocalDate.of(2026, 11, 30), LocalDate.now(utcClock));
        assertEquals(LocalDate.of(2026, 12, 1), LocalDate.now(vnClock));

        com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository poRepo = mock(
                com.aquasuite.ims.repository.purchasing.PurchaseOrderRepository.class);
        when(poRepo.countByPoCodeStartingWith(anyString())).thenReturn(0L);
        when(poRepo.existsByPoCode(anyString())).thenReturn(false);

        PoCodeGenerator poGen = new PoCodeGenerator(poRepo);
        poGen.setPurchasingClock(vnClock);
        assertTrue(poGen.generatePoCode().startsWith("PO-202612-"));

        SupplierQuotationRepository sqRepo = mock(SupplierQuotationRepository.class);
        UUID sqId = UUID.randomUUID();
        UUID supplierId = UUID.randomUUID();
        when(sqRepo.findById(sqId)).thenReturn(Optional.of(SupplierQuotation.builder()
                .supplierQuotationId(sqId)
                .quotationCode("SQ-202611-0001")
                .supplierId(supplierId)
                .status(SupplierQuotationStatus.ACTIVE)
                .quotationDate(LocalDate.of(2026, 11, 1))
                .validUntil(LocalDate.of(2026, 11, 30))
                .createdBy(UUID.randomUUID())
                .build()));

        SupplierQuotationServiceImpl sqService = new SupplierQuotationServiceImpl(
                sqRepo,
                mock(SupplierQuotationAttachmentRepository.class),
                mock(SupplierVariantMappingRepository.class),
                mock(QuotationRequestRepository.class),
                mock(SupplierRepository.class),
                mock(CatalogLookupService.class),
                mock(IamQueryService.class),
                mock(QuotationRequestService.class),
                mock(SqCodeGenerator.class),
                mock(PrivateObjectStorageService.class),
                Optional.empty());
        sqService.setPurchasingClock(vnClock);

        assertTrue(sqService.getDetail(sqId).expired(),
                "Vào 00:30 ngày 01/12 giờ VN, báo giá hạn 30/11 phải bị tính là hết hạn dù UTC vẫn là 30/11");
    }
}
