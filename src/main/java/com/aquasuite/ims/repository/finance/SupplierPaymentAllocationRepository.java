package com.aquasuite.ims.repository.finance;

import com.aquasuite.ims.entity.finance.SupplierPaymentAllocation;
import com.aquasuite.ims.enums.finance.SupplierAllocationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface SupplierPaymentAllocationRepository extends JpaRepository<SupplierPaymentAllocation, UUID> {

    List<SupplierPaymentAllocation> findByVoucherIdAndStatus(UUID voucherId, SupplierAllocationStatus status);

    List<SupplierPaymentAllocation> findByVoucherIdInAndStatus(
            Collection<UUID> voucherIds, SupplierAllocationStatus status);

    List<SupplierPaymentAllocation> findBySupplierInvoiceIdAndStatus(
            UUID supplierInvoiceId, SupplierAllocationStatus status);

    List<SupplierPaymentAllocation> findBySupplierInvoiceIdInAndStatus(
            Collection<UUID> supplierInvoiceIds, SupplierAllocationStatus status);

    @Query("""
            SELECT COALESCE(SUM(a.discountAmount), 0)
            FROM SupplierPaymentAllocation a, PaymentVoucher v
            WHERE a.voucherId = v.voucherId
              AND a.status = com.aquasuite.ims.enums.finance.SupplierAllocationStatus.ACTIVE
              AND v.status = com.aquasuite.ims.enums.finance.PaymentVoucherStatus.PAID
              AND v.voucherDate BETWEEN :from AND :to
            """)
    BigDecimal sumActivePaymentDiscountsBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
