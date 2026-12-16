package com.aquasuite.ims.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "supplier_invoice_grn_links",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_supplier_invoice_grn", columnNames = {"supplier_invoice_id", "goods_receipt_id"})
        },
        indexes = {
                @Index(name = "idx_supplier_invoice_grn_invoice", columnList = "supplier_invoice_id"),
                @Index(name = "idx_supplier_invoice_grn_receipt", columnList = "goods_receipt_id")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierInvoiceGrnLink {

    @Id
    @Column(name = "link_id", nullable = false, updatable = false)
    private UUID linkId;

    @Column(name = "supplier_invoice_id", nullable = false, updatable = false)
    private UUID supplierInvoiceId;

    @Column(name = "goods_receipt_id", nullable = false, updatable = false)
    private UUID goodsReceiptId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (linkId == null) linkId = UUID.randomUUID();
        if (createdAt == null) createdAt = OffsetDateTime.now();
    }
}
