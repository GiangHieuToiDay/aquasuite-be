package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.QuotationRequestItem;
import com.aquasuite.ims.enums.purchasing.RfqStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface QuotationRequestItemRepository extends JpaRepository<QuotationRequestItem, UUID> {

    @Query("""
            SELECT i FROM QuotationRequestItem i
            JOIN FETCH i.quotationRequest q
            WHERE i.variantId IN :variantIds
              AND q.status IN :statuses
            ORDER BY q.createdAt DESC
            """)
    List<QuotationRequestItem> findByVariantIdInAndRequestStatusIn(
            @Param("variantIds") Collection<UUID> variantIds,
            @Param("statuses") Collection<RfqStatus> statuses);

    List<QuotationRequestItem> findByQuotationRequestRfqIdOrderBySortOrderAsc(UUID rfqId);
}
