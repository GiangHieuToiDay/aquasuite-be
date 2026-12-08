package com.aquasuite.ims.service.purchasing;

import com.aquasuite.ims.entity.purchasing.SupplierContract;
import com.aquasuite.ims.enums.purchasing.SupplierContractEffectiveStatus;
import com.aquasuite.ims.enums.purchasing.SupplierContractStatus;
import com.aquasuite.ims.service.purchasing.helper.ContractEffectiveStatusResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContractEffectiveStatusResolverTest {

    private final ContractEffectiveStatusResolver resolver = new ContractEffectiveStatusResolver();

    @Test
    @DisplayName("Tính đúng trạng thái hiệu lực động tại các mốc biên effective_from và effective_to")
    void resolvesBoundaryDates() {
        SupplierContract contract = SupplierContract.builder()
                .status(SupplierContractStatus.ACTIVE)
                .effectiveFrom(LocalDate.of(2026, 12, 1))
                .effectiveTo(LocalDate.of(2026, 12, 31))
                .build();

        assertEquals(SupplierContractEffectiveStatus.NOT_YET_EFFECTIVE,
                resolver.resolve(contract, LocalDate.of(2026, 11, 30)));
        assertFalse(resolver.isEffectiveOn(contract, LocalDate.of(2026, 11, 30)));

        assertEquals(SupplierContractEffectiveStatus.EFFECTIVE,
                resolver.resolve(contract, LocalDate.of(2026, 12, 1)));
        assertTrue(resolver.isEffectiveOn(contract, LocalDate.of(2026, 12, 1)));

        assertEquals(SupplierContractEffectiveStatus.EFFECTIVE,
                resolver.resolve(contract, LocalDate.of(2026, 12, 31)));
        assertTrue(resolver.isEffectiveOn(contract, LocalDate.of(2026, 12, 31)));

        assertEquals(SupplierContractEffectiveStatus.EXPIRED,
                resolver.resolve(contract, LocalDate.of(2027, 1, 1)));
        assertFalse(resolver.isEffectiveOn(contract, LocalDate.of(2027, 1, 1)));

        contract.setStatus(SupplierContractStatus.TERMINATED);
        assertEquals(SupplierContractEffectiveStatus.TERMINATED,
                resolver.resolve(contract, LocalDate.of(2026, 12, 15)));

        contract.setStatus(SupplierContractStatus.ARCHIVED);
        assertEquals(SupplierContractEffectiveStatus.ARCHIVED,
                resolver.resolve(contract, LocalDate.of(2026, 12, 15)));
    }
}
