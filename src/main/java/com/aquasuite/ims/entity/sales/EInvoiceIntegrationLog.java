package com.aquasuite.ims.entity.sales;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(
        name = "einvoice_integration_logs",
        indexes = {
                @Index(name = "idx_einvoice_integration_logs_invoice", columnList = "invoice_id, created_at")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EInvoiceIntegrationLog {

    @Id
    @Column(name = "log_id", nullable = false, updatable = false)
    private UUID logId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "idempotency_key")
    private UUID idempotencyKey;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "action_name", nullable = false, length = 50)
    private String actionName;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_summary", columnDefinition = "jsonb")
    private Map<String, Object> requestSummary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_summary", columnDefinition = "jsonb")
    private Map<String, Object> responseSummary;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (logId == null) logId = UUID.randomUUID();
        if (createdAt == null) createdAt = OffsetDateTime.now();
    }
}
