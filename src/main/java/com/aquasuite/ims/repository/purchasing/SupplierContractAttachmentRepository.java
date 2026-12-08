package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierContractAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupplierContractAttachmentRepository extends JpaRepository<SupplierContractAttachment, UUID> {

    Optional<SupplierContractAttachment> findByAttachmentIdAndSupplierContract_SupplierContractId(
            UUID attachmentId, UUID supplierContractId);
}
