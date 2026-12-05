package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.CashAccount;
import com.aquasuite.ims.enums.finance.CashAccountStatus;
import com.aquasuite.ims.enums.finance.CashAccountType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CashAccountRepository extends JpaRepository<CashAccount, UUID> {

    boolean existsByAccountCodeIgnoreCase(String accountCode);

    Optional<CashAccount> findByAccountCodeIgnoreCase(String accountCode);

    List<CashAccount> findAllByOrderByAccountTypeAscIsDefaultDescAccountCodeAsc();

    List<CashAccount> findByStatusOrderByAccountTypeAscIsDefaultDescAccountCodeAsc(CashAccountStatus status);

    Optional<CashAccount> findFirstByAccountTypeAndIsDefaultTrueAndStatus(
            CashAccountType accountType, CashAccountStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CashAccount c WHERE c.cashAccountId = :id")
    Optional<CashAccount> findByIdForUpdate(@Param("id") UUID id);
}
