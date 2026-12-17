package com.aquasuite.ims.service.crm;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.crm.response.CustomerDashboardResponse;
import com.aquasuite.ims.dto.finance.response.CustomerCreditSummaryResponse;
import com.aquasuite.ims.dto.finance.response.CustomerDebtDetailResponse;
import com.aquasuite.ims.dto.iam.response.UserSummaryDto;
import com.aquasuite.ims.dto.sales.response.CustomerOrderSummaryDto;
import com.aquasuite.ims.dto.sales.response.CustomerQuotationSummaryDto;
import com.aquasuite.ims.dto.servicedesk.request.WarrantyRecordFilterRequest;
import com.aquasuite.ims.dto.servicedesk.request.WarrantyTicketFilterRequest;
import com.aquasuite.ims.dto.servicedesk.response.WarrantyRecordListItemResponse;
import com.aquasuite.ims.dto.servicedesk.response.WarrantyTicketListItemResponse;
import com.aquasuite.ims.entity.crm.Customer;
import com.aquasuite.ims.enums.crm.CustomerType;
import com.aquasuite.ims.enums.finance.DebtStatus;
import com.aquasuite.ims.enums.servicedesk.WarrantyDisplayStatus;
import com.aquasuite.ims.enums.servicedesk.WarrantyTicketStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.crm.CrmErrorCode;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.service.crm.impl.CustomerDashboardServiceImpl;
import com.aquasuite.ims.service.finance.CustomerDebtService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.service.servicedesk.WarrantyRecordService;
import com.aquasuite.ims.service.servicedesk.WarrantyTicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerDashboardServiceImplTest {

    @Mock private CustomerRepository customerRepository;
    @Mock private IamQueryService iamApi;
    @Mock private SalesQueryService salesApi;
    @Mock private CustomerDebtService customerDebtService;
    @Mock private WarrantyRecordService warrantyRecordService;
    @Mock private WarrantyTicketService warrantyTicketService;

    @InjectMocks
    private CustomerDashboardServiceImpl dashboardService;

    private UUID customerId;
    private UUID userId;
    private Customer customer;

    @BeforeEach
    void setUp() {
        customerId = UUID.randomUUID();
        userId = UUID.randomUUID();
        customer = Customer.builder()
                .customerId(customerId)
                .userId(userId)
                .customerCode("CUST-001")
                .customerName("Cong ty ABC")
                .phone("0912345678")
                .email("abc@example.com")
                .customerType(CustomerType.CONTRACTOR)
                .companyName("ABC Corp")
                .taxCode("0101234567")
                .projects(new String[]{"Du an Vinhomes"})
                .creditLimit(new BigDecimal("100000000"))
                .creditTermDays(30)
                .status("ACTIVE")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    @Test
    void getDashboardAggregatesAllSectionsAndIncludesDebtForOwnerOrAccountant() {
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(iamApi.getUserById(userId)).thenReturn(UserSummaryDto.builder()
                .id(userId).username("abc_user").email("abc@example.com").status("ACTIVE").build());
        when(salesApi.findCustomerOrderSummaries(customerId)).thenReturn(List.of(
                CustomerOrderSummaryDto.builder().orderId(UUID.randomUUID()).orderCode("SO-1")
                        .orderStatus("COMPLETED").totalAmount(new BigDecimal("5000000")).build(),
                CustomerOrderSummaryDto.builder().orderId(UUID.randomUUID()).orderCode("SO-2")
                        .orderStatus("CANCELLED").totalAmount(new BigDecimal("9000000")).build()
        ));
        when(salesApi.findCustomerQuotationSummaries(customerId)).thenReturn(List.of(
                CustomerQuotationSummaryDto.builder().quotationId(UUID.randomUUID()).quotationCode("QT-1").build()
        ));
        when(warrantyRecordService.searchRecords(any(WarrantyRecordFilterRequest.class))).thenReturn(
                PageResponse.of(List.of(
                        WarrantyRecordListItemResponse.builder()
                                .warrantyRecordId(UUID.randomUUID())
                                .warrantyCode("WAR-1")
                                .displayStatus(WarrantyDisplayStatus.ACTIVE)
                                .build(),
                        WarrantyRecordListItemResponse.builder()
                                .warrantyRecordId(UUID.randomUUID())
                                .warrantyCode("WAR-2")
                                .displayStatus(WarrantyDisplayStatus.CLAIMED)
                                .build()
                ), 0, 100, 2, 1));
        when(warrantyTicketService.list(any(WarrantyTicketFilterRequest.class))).thenReturn(
                PageResponse.of(List.of(
                        WarrantyTicketListItemResponse.builder()
                                .ticketId(UUID.randomUUID())
                                .ticketCode("TCK-1")
                                .status(WarrantyTicketStatus.NEW)
                                .build()
                ), 0, 100, 1, 1));

        CustomerCreditSummaryResponse credit = CustomerCreditSummaryResponse.builder()
                .customerId(customerId)
                .customerCode("KH001")
                .customerName("Nguyen Van A")
                .customerStatus("ACTIVE")
                .creditTermDays(30)
                .creditLimit(new BigDecimal("20000000"))
                .outstandingBalance(BigDecimal.ZERO)
                .overdueBalance(BigDecimal.ZERO)
                .availableCredit(new BigDecimal("20000000"))
                .debtStatus(DebtStatus.WITHIN_TERM)
                .build();
        CustomerDebtDetailResponse debt = new CustomerDebtDetailResponse(
                null, null, List.of(), List.of(), List.of(), List.of(), BigDecimal.ZERO, List.of());
        when(customerDebtService.creditSummary(customerId)).thenReturn(credit);
        when(customerDebtService.detail(customerId)).thenReturn(debt);

        CustomerDashboardResponse res = dashboardService.getDashboard(customerId, true);

        assertTrue(res.hasLoginAccount());
        assertEquals("abc_user", res.linkedUsername());
        assertEquals(2, res.kpi().totalOrders());
        assertEquals(1, res.kpi().completedOrders());
        assertEquals(new BigDecimal("5000000"), res.kpi().totalSpent());
        assertEquals(1, res.kpi().totalQuotations());
        assertEquals(2, res.kpi().totalWarrantyCards());
        assertEquals(1, res.kpi().activeWarrantyCards());
        assertEquals(1, res.kpi().claimedWarrantyCards());
        assertEquals(1, res.kpi().openWarrantyTickets());
        assertNotNull(res.debtDetail());
        assertSame(credit, res.creditSummary());
    }

    @Test
    void getDashboardOmitsFullDebtDetailWhenIncludeFullDebtFalse() {
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(iamApi.getUserById(userId)).thenReturn(null);
        when(salesApi.findCustomerOrderSummaries(customerId)).thenReturn(List.of());
        when(salesApi.findCustomerQuotationSummaries(customerId)).thenReturn(List.of());
        when(warrantyRecordService.searchRecords(any())).thenReturn(PageResponse.of(List.of(), 0, 100, 0, 0));
        when(warrantyTicketService.list(any())).thenReturn(PageResponse.of(List.of(), 0, 100, 0, 0));
        CustomerCreditSummaryResponse credit = CustomerCreditSummaryResponse.builder()
                .customerId(customerId)
                .customerCode("KH001")
                .customerName("Nguyen Van A")
                .customerStatus("ACTIVE")
                .debtStatus(DebtStatus.WITHIN_TERM)
                .build();
        when(customerDebtService.creditSummary(customerId)).thenReturn(credit);

        CustomerDashboardResponse res = dashboardService.getDashboard(customerId, false);

        assertNull(res.debtDetail());
        assertSame(credit, res.creditSummary());
        verify(customerDebtService, never()).detail(any());
    }

    @Test
    void getDashboardThrowsWhenCustomerMissing() {
        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class,
                () -> dashboardService.getDashboard(customerId, true));
        assertEquals(CrmErrorCode.CUSTOMER_NOT_FOUND, ex.getErrorCode());
    }
}
