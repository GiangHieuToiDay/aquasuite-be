package com.aquasuite.ims.service.dashboard;

import com.aquasuite.ims.dto.dashboard.response.DashboardOverviewResponse;
import com.aquasuite.ims.testsupport.PostgreSqlIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Chạy các truy vấn dashboard trên schema Flyway thật của PostgreSQL. */
@SpringBootTest
class DashboardPostgresIT extends PostgreSqlIntegrationTestSupport {
    @Autowired DashboardService dashboardService;
    @Autowired JdbcTemplate jdbc;

    @Test
    void overviewAggregatesOrdersAndReceiptsByVietnamDay() {
        String tag = "DB" + System.nanoTime();
        UUID customer = UUID.randomUUID(), actor = UUID.randomUUID();
        jdbc.update("INSERT INTO users(id, username, email, password_hash, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                actor, tag + "-" + actor, actor + "@example.invalid", "{disabled-test-account}");
        jdbc.update("INSERT INTO customers(customer_id, customer_code, customer_name, phone) VALUES (?, ?, 'Dashboard', ?)",
                customer, tag, "08" + System.nanoTime() % 100000000L);
        // 2030-01-01 23:30 +07 phải được tính vào ngày 2030-01-01 dù theo UTC là 16:30 cùng ngày.
        UUID active = order(tag + "-A", customer, "PROCESSING", "2030-01-01T23:30:00+07:00", "100");
        order(tag + "-B", customer, "PENDING_CONFIRMATION", "2030-01-02T08:00:00+07:00", "50");
        order(tag + "-C", customer, "CANCELLED", "2030-01-02T09:00:00+07:00", "999");
        // 2030-01-03 00:10 +07 nằm ngoài khoảng [01, 02].
        order(tag + "-D", customer, "PROCESSING", "2030-01-03T00:10:00+07:00", "777");
        jdbc.update("""
                INSERT INTO transactions(transaction_id, transaction_code, transaction_type, category, customer_id, order_id,
                                         amount, payment_method, transaction_date, status, created_by)
                VALUES (?, ?, 'RECEIPT', 'SALES', ?, ?, 40, 'CASH', ?, 'VERIFIED', ?)
                """, UUID.randomUUID(), tag + "-T", customer, active, OffsetDateTime.parse("2030-01-02T10:00:00+07:00"), actor);

        DashboardOverviewResponse result = dashboardService.overview(LocalDate.of(2030, 1, 1), LocalDate.of(2030, 1, 2));

        assertThat(result.orders().count()).isEqualTo(2);
        assertThat(result.orders().value()).isEqualByComparingTo("150");
        assertThat(result.cash().collected()).isEqualByComparingTo("40");
        assertThat(result.dailyTrend()).hasSize(2);
        assertThat(result.dailyTrend().get(0).orderValue()).isEqualByComparingTo("100");
        assertThat(result.dailyTrend().get(1).orderCount()).isEqualTo(1);
        assertThat(result.dailyTrend().get(1).collected()).isEqualByComparingTo("40");
        assertThat(result.pendingWork().ordersPendingConfirmation()).isGreaterThanOrEqualTo(1);
        assertThat(result.pendingWork().receiptsUnallocated()).isGreaterThanOrEqualTo(1);
        assertThat(result.lowStockItems()).isNotNull();
    }

    private UUID order(String code, UUID customer, String status, String at, String total) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO orders(order_id, order_code, customer_id, order_channel, order_status, payment_status, order_date, total_amount) "
                + "VALUES (?, ?, ?, 'COUNTER', ?, 'UNPAID', ?, " + total + ")", id, code, customer, status, OffsetDateTime.parse(at));
        return id;
    }
}
