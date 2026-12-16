package com.aquasuite.ims.repository.sales;

import com.aquasuite.ims.entity.sales.EInvoiceIntegrationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EInvoiceIntegrationLogRepository extends JpaRepository<EInvoiceIntegrationLog, UUID> {

    List<EInvoiceIntegrationLog> findByInvoiceIdOrderByCreatedAtDesc(UUID invoiceId);

    Optional<EInvoiceIntegrationLog> findFirstByInvoiceIdAndActionNameAndIdempotencyKeyAndStatus(
            UUID invoiceId, String actionName, UUID idempotencyKey, String status);

    long countByStatus(String status);
}
