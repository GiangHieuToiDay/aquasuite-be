package com.aquasuite.ims.repository.sales;

import com.aquasuite.ims.entity.sales.Quotation;
import com.aquasuite.ims.enums.sales.QuotationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface QuotationRepository extends JpaRepository<Quotation, UUID>, JpaSpecificationExecutor<Quotation> {

    Optional<Quotation> findByQuotationCodeAndRevisionNo(String quotationCode, Integer revisionNo);

    List<Quotation> findByQuotationCodeOrderByRevisionNoDesc(String quotationCode);

    @Query("select distinct q.quotationCode from Quotation q where q.quotationCode like concat(:prefix, '%')")
    List<String> findCodesByPrefix(@Param("prefix") String prefix);

    boolean existsByQuotationCodeAndStatusIn(String quotationCode, Collection<QuotationStatus> statuses);

    List<Quotation> findByQuotationCodeAndQuotationIdNot(String quotationCode, UUID quotationId);

    List<Quotation> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    List<Quotation> findByCustomerIdAndStatusNotInOrderByCreatedAtDesc(
            UUID customerId, Collection<QuotationStatus> excludedStatuses);
}
