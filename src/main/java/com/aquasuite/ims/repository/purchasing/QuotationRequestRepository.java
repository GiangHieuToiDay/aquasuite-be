package com.aquasuite.ims.repository.purchasing;

import com.aquasuite.ims.entity.purchasing.QuotationRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface QuotationRequestRepository
        extends JpaRepository<QuotationRequest, UUID>, JpaSpecificationExecutor<QuotationRequest> {

    @Query("SELECT MAX(q.rfqCode) FROM QuotationRequest q WHERE q.rfqCode LIKE :prefix")
    Optional<String> findMaxRfqCodeWithPrefix(@Param("prefix") String prefix);
}
