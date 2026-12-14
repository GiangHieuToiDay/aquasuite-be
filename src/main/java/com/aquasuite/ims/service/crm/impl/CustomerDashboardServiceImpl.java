package com.aquasuite.ims.service.crm.impl;

import com.aquasuite.ims.common.PageResponse;
import com.aquasuite.ims.dto.crm.response.CustomerDashboardResponse;
import com.aquasuite.ims.dto.crm.response.CustomerResponse;
import com.aquasuite.ims.dto.crm.response.DeliveryAddressResponse;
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
import com.aquasuite.ims.entity.crm.DeliveryAddressItem;
import com.aquasuite.ims.enums.servicedesk.WarrantyDisplayStatus;
import com.aquasuite.ims.enums.servicedesk.WarrantyTicketStatus;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.crm.CrmErrorCode;
import com.aquasuite.ims.repository.crm.CustomerRepository;
import com.aquasuite.ims.service.crm.CustomerDashboardService;
import com.aquasuite.ims.service.finance.CustomerDebtService;
import com.aquasuite.ims.service.iam.IamQueryService;
import com.aquasuite.ims.service.sales.SalesQueryService;
import com.aquasuite.ims.service.servicedesk.WarrantyRecordService;
import com.aquasuite.ims.service.servicedesk.WarrantyTicketService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Read-only Customer 360 aggregator. Kept separate from CustomerServiceImpl
 * to avoid Spring circular dependencies with Sales, Finance, and ServiceDesk.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerDashboardServiceImpl implements CustomerDashboardService {

    private final CustomerRepository customerRepository;
    private final IamQueryService iamApi;
    private final SalesQueryService salesApi;
    private final CustomerDebtService customerDebtService;
    private final WarrantyRecordService warrantyRecordService;
    private final WarrantyTicketService warrantyTicketService;

    @Override
    @Transactional(readOnly = true)
    public CustomerDashboardResponse getDashboard(UUID customerId, boolean includeFullDebt) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new AppException(CrmErrorCode.CUSTOMER_NOT_FOUND));

        UserSummaryDto linkedUser = null;
        if (customer.getUserId() != null) {
            try {
                linkedUser = iamApi.getUserById(customer.getUserId());
            } catch (Exception ex) {
                log.warn("Unable to resolve linked IAM user {} for customer {}: {}",
                        customer.getUserId(), customerId, ex.getMessage());
            }
        }

        List<CustomerOrderSummaryDto> orders = salesApi.findCustomerOrderSummaries(customerId);
        List<CustomerQuotationSummaryDto> quotations = salesApi.findCustomerQuotationSummaries(customerId);

        WarrantyRecordFilterRequest cardFilter = new WarrantyRecordFilterRequest();
        cardFilter.setCustomerId(customerId);
        cardFilter.setPage(0);
        cardFilter.setSize(100);
        cardFilter.setSortBy("createdAt");
        cardFilter.setDirection("desc");
        PageResponse<WarrantyRecordListItemResponse> cardPage = warrantyRecordService.searchRecords(cardFilter);
        List<WarrantyRecordListItemResponse> warrantyCards = cardPage != null ? cardPage.getItems() : List.of();

        WarrantyTicketFilterRequest ticketFilter = WarrantyTicketFilterRequest.builder()
                .customerId(customerId)
                .page(0)
                .size(100)
                .build();
        PageResponse<WarrantyTicketListItemResponse> ticketPage = warrantyTicketService.list(ticketFilter);
        List<WarrantyTicketListItemResponse> warrantyTickets = ticketPage != null ? ticketPage.getItems() : List.of();

        CustomerCreditSummaryResponse creditSummary = customerDebtService.creditSummary(customerId);
        CustomerDebtDetailResponse debtDetail = includeFullDebt ? customerDebtService.detail(customerId) : null;

        int completedOrders = (int) orders.stream()
                .filter(o -> "COMPLETED".equalsIgnoreCase(o.orderStatus()))
                .count();
        BigDecimal totalSpent = orders.stream()
                .filter(o -> !"CANCELLED".equalsIgnoreCase(o.orderStatus()) && !"DRAFT".equalsIgnoreCase(o.orderStatus()))
                .map(CustomerOrderSummaryDto::totalAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int activeCards = (int) warrantyCards.stream()
                .filter(c -> c.displayStatus() == WarrantyDisplayStatus.ACTIVE)
                .count();
        int claimedCards = (int) warrantyCards.stream()
                .filter(c -> c.displayStatus() == WarrantyDisplayStatus.CLAIMED)
                .count();
        int openTickets = (int) warrantyTickets.stream()
                .filter(t -> t.status() == WarrantyTicketStatus.NEW || t.status() == WarrantyTicketStatus.IN_PROGRESS)
                .count();

        CustomerDashboardResponse.KpiSummary kpi = CustomerDashboardResponse.KpiSummary.builder()
                .totalOrders(orders.size())
                .completedOrders(completedOrders)
                .totalSpent(totalSpent)
                .totalQuotations(quotations.size())
                .totalWarrantyCards(warrantyCards.size())
                .activeWarrantyCards(activeCards)
                .claimedWarrantyCards(claimedCards)
                .totalWarrantyTickets(warrantyTickets.size())
                .openWarrantyTickets(openTickets)
                .build();

        List<String> projects = customer.getProjects() != null
                ? Arrays.stream(customer.getProjects()).filter(Objects::nonNull).toList()
                : List.of();

        List<DeliveryAddressResponse> deliveryAddresses = customer.getDeliveryAddresses().stream()
                .filter(item -> !item.isDeleted())
                .map(item -> toDeliveryAddressDto(customerId, item))
                .toList();

        return CustomerDashboardResponse.builder()
                .profile(toCustomerResponse(customer))
                .hasLoginAccount(customer.getUserId() != null)
                .linkedUsername(linkedUser != null ? linkedUser.username() : null)
                .linkedAccountEmail(linkedUser != null ? linkedUser.email() : null)
                .linkedAccountStatus(linkedUser != null ? linkedUser.status() : null)
                .projects(projects)
                .deliveryAddresses(deliveryAddresses)
                .kpi(kpi)
                .orders(orders)
                .quotations(quotations)
                .warrantyCards(warrantyCards)
                .warrantyTickets(warrantyTickets)
                .creditSummary(creditSummary)
                .debtDetail(debtDetail)
                .build();
    }

    private DeliveryAddressResponse toDeliveryAddressDto(UUID customerId, DeliveryAddressItem item) {
        return DeliveryAddressResponse.builder()
                .addressId(item.getAddressId())
                .customerId(customerId)
                .label(item.getLabel())
                .recipientName(item.getRecipientName())
                .phone(item.getPhone())
                .streetAddress(item.getStreetAddress())
                .addressText(item.getAddressText())
                .ward(item.getWard())
                .district(item.getDistrict())
                .province(item.getProvince())
                .isDefault(item.isDefault())
                .createdAt(item.getCreatedAt())
                .updatedAt(item.getUpdatedAt())
                .build();
    }

    private CustomerResponse toCustomerResponse(Customer c) {
        String addressStr = (c.getAddress() != null && c.getAddress().length > 0)
                ? String.join(", ", c.getAddress())
                : null;
        String name = c.getCustomerName();
        if (name == null || name.isBlank() || "Walk-in Retail Customer".equalsIgnoreCase(name.trim())) {
            name = "Khách lẻ tại quầy";
        }
        String phone = c.getPhone();
        if (phone == null || phone.isBlank() || "0000000000".equals(phone.trim())) {
            phone = null;
        }
        return CustomerResponse.builder()
                .customerId(c.getCustomerId())
                .userId(c.getUserId())
                .customerCode(c.getCustomerCode())
                .customerName(name)
                .phone(phone)
                .email(c.getEmail())
                .customerType(c.getCustomerType())
                .taxCode(c.getTaxCode())
                .companyName(c.getCompanyName())
                .address(addressStr)
                .creditLimit(c.getCreditLimit())
                .creditTermDays(c.getCreditTermDays())
                .status(c.getStatus())
                .createdAt(c.getCreatedAt())
                .updatedAt(c.getUpdatedAt())
                .build();
    }
}
