package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierQuotationAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupplierQuotationAttachmentRepository extends JpaRepository<SupplierQuotationAttachment, UUID> {

    Optional<SupplierQuotationAttachment> findByAttachmentIdAndSupplierQuotationSupplierQuotationId(
            UUID attachmentId, UUID supplierQuotationId);
}
