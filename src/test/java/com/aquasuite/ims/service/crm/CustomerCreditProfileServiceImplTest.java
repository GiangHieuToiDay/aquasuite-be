package com.aquasuite.ims.service.crm;

import com.aquasuite.ims.event.crm.CustomerCreditProfileUpdatedEvent;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.dto.crm.request.UpdateCustomerCreditProfileRequest;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.service.crm.impl.CustomerCreditProfileServiceImpl;
import com.aquasuite.ims.service.iam.UserAccountService;
import com.aquasuite.ims.dto.finance.response.CustomerCreditSummaryResponse;
import com.aquasuite.ims.dto.iam.response.CreditApprovalGrantDto;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.crm.CrmErrorCode;
import com.aquasuite.ims.service.finance.CustomerDebtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerCreditProfileServiceImplTest {
    @Mock private CustomerRepository customerRepository;
    @Mock private UserAccountService approvalGrantApi;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private CustomerDebtService customerDebtService;

    @Test
    void approvedGrantUpdatesProfileAndAuditsInitiatorAndApprover() {
        UUID customerId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        Customer customer = Customer.builder().customerId(customerId).customerCode("KH-1")
                .customerName("An Khang").phone("0900000000").status("ACTIVE").creditLimit(BigDecimal.ZERO).build();
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(approvalGrantApi.consumeCreditProfileGrant(eq(requesterId), eq("grant"), eq(customerId),
                eq(new BigDecimal("20000000")), eq(15))).thenReturn(new CreditApprovalGrantDto(ownerId, requesterId, customerId));
        CustomerCreditProfileServiceImpl service = new CustomerCreditProfileServiceImpl(customerRepository, approvalGrantApi, eventPublisher);

        var result = service.update(customerId, requesterId, request());

        assertEquals(new BigDecimal("20000000"), result.creditLimit());
        assertEquals(15, result.creditTermDays());
        ArgumentCaptor<CustomerCreditProfileUpdatedEvent> event = ArgumentCaptor.forClass(CustomerCreditProfileUpdatedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertEquals(ownerId, event.getValue().approvedBy());
        assertEquals(requesterId, event.getValue().requestedBy());
    }

    @Test
    void blockedCustomerDoesNotConsumeAnApprovalGrant() {
        UUID customerId = UUID.randomUUID();
        Customer customer = Customer.builder().customerId(customerId).customerCode("KH-1")
                .customerName("Blocked").phone("0900000000").status("BLOCKED").build();
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        CustomerCreditProfileServiceImpl service = new CustomerCreditProfileServiceImpl(customerRepository, approvalGrantApi, eventPublisher);

        assertThrows(AppException.class, () -> service.update(customerId, UUID.randomUUID(), request()));
        verify(approvalGrantApi, never()).consumeCreditProfileGrant(any(), any(), any(), any(), any());
    }

    @Test
    void updateCreditLimitRejectsWhenCustomerStillHasOutstandingDebt() {
        UUID customerId = UUID.randomUUID();
        Customer customer = Customer.builder().customerId(customerId).customerCode("KH-1")
                .customerName("An Khang").phone("0900000000").status("ACTIVE")
                .creditLimit(new BigDecimal("10000000")).creditTermDays(15).build();
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(customerDebtService.creditSummary(customerId)).thenReturn(CustomerCreditSummaryResponse.builder()
                .customerId(customerId)
                .creditLimit(new BigDecimal("10000000"))
                .outstandingBalance(new BigDecimal("5000000"))
                .availableCredit(new BigDecimal("5000000"))
                .build());
        CustomerCreditProfileServiceImpl service = new CustomerCreditProfileServiceImpl(customerRepository, approvalGrantApi, eventPublisher);
        service.setCustomerDebtService(customerDebtService);

        AppException ex = assertThrows(AppException.class, () -> service.update(customerId, UUID.randomUUID(), request()));
        assertEquals(CrmErrorCode.CUSTOMER_HAS_OUTSTANDING_DEBT, ex.getErrorCode());
        verify(approvalGrantApi, never()).consumeCreditProfileGrant(any(), any(), any(), any(), any());
    }

    @Test
    void updateCreditLimitSucceedsAfterCustomerPaysOffDebt() {
        UUID customerId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        Customer customer = Customer.builder().customerId(customerId).customerCode("KH-1")
                .customerName("An Khang").phone("0900000000").status("ACTIVE")
                .creditLimit(new BigDecimal("10000000")).creditTermDays(15).build();
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(customerDebtService.creditSummary(customerId)).thenReturn(CustomerCreditSummaryResponse.builder()
                .customerId(customerId)
                .creditLimit(new BigDecimal("10000000"))
                .outstandingBalance(BigDecimal.ZERO)
                .availableCredit(new BigDecimal("10000000"))
                .build());
        when(approvalGrantApi.consumeCreditProfileGrant(eq(requesterId), eq("grant"), eq(customerId),
                eq(new BigDecimal("20000000")), eq(15))).thenReturn(new CreditApprovalGrantDto(ownerId, requesterId, customerId));
        CustomerCreditProfileServiceImpl service = new CustomerCreditProfileServiceImpl(customerRepository, approvalGrantApi, eventPublisher);
        service.setCustomerDebtService(customerDebtService);

        var result = service.update(customerId, requesterId, request());

        assertEquals(new BigDecimal("20000000"), result.creditLimit());
        assertEquals(15, result.creditTermDays());
    }

    private UpdateCustomerCreditProfileRequest request() {
        UpdateCustomerCreditProfileRequest request = new UpdateCustomerCreditProfileRequest();
        request.setCreditLimit(new BigDecimal("20000000"));
        request.setCreditTermDays(15);
        request.setApprovalToken("grant");
        request.setReason("Duyệt tại quầy");
        return request;
    }
}
