package com.aquasuite.ims.repository.sales;

import com.aquasuite.ims.entity.sales.EInvoiceErrorNotice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface EInvoiceErrorNoticeRepository extends JpaRepository<EInvoiceErrorNotice, UUID> {

    List<EInvoiceErrorNotice> findByOriginalInvoiceIdOrderByCreatedAtDesc(UUID originalInvoiceId);

    List<EInvoiceErrorNotice> findByResultingInvoiceIdOrderByCreatedAtDesc(UUID resultingInvoiceId);

    List<EInvoiceErrorNotice> findByModificationRequestIdOrderByCreatedAtDesc(UUID modificationRequestId);

    List<EInvoiceErrorNotice> findByModificationRequestIdIn(Collection<UUID> modificationRequestIds);

    List<EInvoiceErrorNotice> findByOriginalInvoiceIdIn(Collection<UUID> originalInvoiceIds);
}
