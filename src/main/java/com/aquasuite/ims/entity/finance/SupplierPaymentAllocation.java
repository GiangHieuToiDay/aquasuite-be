package com.aquasuite.ims.entity.finance;

import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "supplier_payment_allocations",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_supplier_payment_voucher_invoice", columnNames = {"voucher_id", "supplier_invoice_id"})
        },
        indexes = {
                @Index(name = "idx_supplier_payment_alloc_voucher", columnList = "voucher_id, status"),
                @Index(name = "idx_supplier_payment_alloc_invoice", columnList = "supplier_invoice_id, status")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierPaymentAllocation {

    @Id
    @Column(name = "allocation_id", nullable = false, updatable = false)
    private UUID allocationId;

    @Column(name = "voucher_id", nullable = false, updatable = false)
    private UUID voucherId;

    @Column(name = "supplier_invoice_id", nullable = false, updatable = false)
    private UUID supplierInvoiceId;

    @Column(name = "allocated_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal allocatedAmount;

    @Column(name = "discount_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private SupplierAllocationStatus status = SupplierAllocationStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "reversed_at")
    private OffsetDateTime reversedAt;

    @PrePersist
    public void prePersist() {
        if (allocationId == null) allocationId = UUID.randomUUID();
        if (discountAmount == null) discountAmount = BigDecimal.ZERO;
        if (status == null) status = SupplierAllocationStatus.ACTIVE;
        if (createdAt == null) createdAt = OffsetDateTime.now();
    }
}
