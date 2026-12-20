package com.aquasuite.ims.service.catalog.impl;

import com.aquasuite.ims.entity.catalog.ProductVariant;
import com.aquasuite.ims.enums.catalog.VariantStatus;
import com.aquasuite.ims.event.catalog.ProductVariantChangedEvent;
import com.aquasuite.ims.repository.catalog.ProductVariantRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class VariantCostServiceImplTest {

    @Mock private ProductVariantRepository variantRepository;
    @Mock private ApplicationEventPublisher eventPublisher;
    @InjectMocks private VariantCostServiceImpl service;

    private final UUID variantId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();

    private ProductVariant variant(String cost) {
        ProductVariant variant = ProductVariant.builder().variantId(variantId).productId(UUID.randomUUID())
                .sku("SP1").variantName("SP 1").unit("Cái").status(VariantStatus.ACTIVE)
                .costPrice(new BigDecimal(cost)).sellingPrice(new BigDecimal("12500")).build();
        lenient().when(variantRepository.findByVariantIdForUpdate(variantId)).thenReturn(Optional.of(variant));
        return variant;
    }

    @ParameterizedTest(name = "tồn {0} giá {1}, nhập {2} giá {3} → {4}")
    @CsvSource({
            "21,   6500, 10,  8000, 6983.87",   // bình quân gia quyền
            "0,    6500, 10,  8000, 8000.00",   // hết tồn: lấy giá nhập
            "-2,   6500, 10,  8000, 8000.00",   // tồn âm: không dùng để bình quân
            "21,   0,    10,  8000, 8000.00",   // chưa có giá vốn cũ: không bình quân với 0
            "4.08, 5000, 2.5, 6000, 5379.94",   // số lượng lẻ (Kg)
    })
    void weightedAverage(String onHand, String oldCost, String qty, String unitCost, String expected) {
        ProductVariant variant = variant(oldCost);

        service.applyReceiptCost(variantId, new BigDecimal(onHand), new BigDecimal(qty),
                new BigDecimal(unitCost), "GRN1", actorId);

        assertThat(variant.getCostPrice()).isEqualByComparingTo(expected);
        assertThat(variant.getSellingPrice()).isEqualByComparingTo("12500");
    }

    @Test
    @DisplayName("Ghi nhật ký giá cũ → giá mới kèm mã phiếu nhập và người nhập")
    void publishesAuditEvent() {
        variant("6500");
        service.applyReceiptCost(variantId, new BigDecimal("21"), BigDecimal.TEN, new BigDecimal("8000"), "GRN1", actorId);

        ArgumentCaptor<ProductVariantChangedEvent> event = ArgumentCaptor.forClass(ProductVariantChangedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().action()).isEqualTo("UPDATED");
        assertThat(event.getValue().actorId()).isEqualTo(actorId);
        assertThat(event.getValue().oldData()).containsEntry("costPrice", new BigDecimal("6500"));
        assertThat(event.getValue().newData()).containsEntry("costPrice", new BigDecimal("6983.87"));
        assertThat(event.getValue().reason()).contains("GRN1");
    }

    @Test
    @DisplayName("Đơn giá 0 hoặc null: giữ nguyên giá vốn, không ghi nhật ký")
    void zeroPriceKeepsCost() {
        ProductVariant variant = variant("6500");
        service.applyReceiptCost(variantId, BigDecimal.ONE, BigDecimal.TEN, BigDecimal.ZERO, "GRN1", actorId);
        service.applyReceiptCost(variantId, BigDecimal.ONE, BigDecimal.TEN, null, "GRN1", actorId);

        assertThat(variant.getCostPrice()).isEqualByComparingTo("6500");
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }
}
