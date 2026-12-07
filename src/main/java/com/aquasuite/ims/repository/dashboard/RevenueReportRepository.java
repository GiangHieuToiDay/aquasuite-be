package com.aquasuite.ims.repository.dashboard;

import com.aquasuite.ims.entity.sales.Order;
import com.aquasuite.ims.repository.dashboard.projection.BrandRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.CategoryRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.DimensionRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.InvoiceRevenueSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.OrderRevenueSummaryProjection;
import com.aquasuite.ims.repository.dashboard.projection.TimeBucketRevenueProjection;
import com.aquasuite.ims.repository.dashboard.projection.TopProductRevenueProjection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository chỉ đọc phục vụ báo cáo phân tích doanh thu (FE-11).
 * Chỉ tính đơn hàng đã xác nhận trở đi (PROCESSING, COMPLETED) cho cơ sở ORDER
 * và hóa đơn đã phát hành (ISSUED) cho cơ sở INVOICE.
 * Kênh POS/IN_STORE được chuẩn hóa về COUNTER.
 */
public interface RevenueReportRepository extends Repository<Order, UUID> {

    // ── Summary Queries ──────────────────────────────────────────────────────

    @Query(value = """
            SELECT COUNT(*) AS orderCount,
                   COALESCE(SUM(o.subtotal), 0) AS grossSales,
                   COALESCE(SUM(o.discount_amount), 0) AS discountAmount,
                   COALESCE(SUM(o.total_amount), 0) AS totalRevenue
            FROM public.orders o
            WHERE o.order_date >= :from
              AND o.order_date < :to
              AND UPPER(o.order_status) IN ('PROCESSING', 'COMPLETED')
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            """, nativeQuery = true)
    OrderRevenueSummaryProjection getOrderSummary(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT COUNT(*) AS invoiceCount,
                   COALESCE(SUM(si.subtotal), 0) AS subtotal,
                   COALESCE(SUM(si.tax_amount), 0) AS taxAmount,
                   COALESCE(SUM(si.total_amount), 0) AS totalRevenue
            FROM public.sales_invoices si
            JOIN public.orders o ON o.order_id = si.order_id
            WHERE UPPER(si.status) = 'ISSUED'
              AND COALESCE(si.issued_at, si.issue_date) >= :from
              AND COALESCE(si.issued_at, si.issue_date) < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            """, nativeQuery = true)
    InvoiceRevenueSummaryProjection getInvoiceSummary(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT COALESCE(SUM(t.amount), 0)
            FROM public.transactions t
            LEFT JOIN public.orders o ON o.order_id = t.order_id
            WHERE UPPER(t.transaction_type) = 'RECEIPT'
              AND UPPER(t.status) = 'VERIFIED'
              AND t.transaction_date >= :from
              AND t.transaction_date < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND (
                        CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                             ELSE UPPER(o.order_channel) END
                    ) = CAST(:channel AS VARCHAR)
                  ))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND UPPER(o.order_type) = CAST(:orderType AS VARCHAR)
                  ))
            """, nativeQuery = true)
    BigDecimal getCollectedCash(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT COALESCE(SUM(t.amount), 0)
            FROM public.transactions t
            LEFT JOIN public.orders o ON o.order_id = t.order_id
            WHERE UPPER(t.transaction_type) = 'EXPENSE'
              AND UPPER(t.category) = 'CUSTOMER_REFUND'
              AND UPPER(t.status) = 'VERIFIED'
              AND t.transaction_date >= :from
              AND t.transaction_date < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND (
                        CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                             ELSE UPPER(o.order_channel) END
                    ) = CAST(:channel AS VARCHAR)
                  ))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND UPPER(o.order_type) = CAST(:orderType AS VARCHAR)
                  ))
            """, nativeQuery = true)
    BigDecimal getRefundedCash(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    // ── Trend Queries (DAY / WEEK / MONTH in Vietnam Timezone) ───────────────

    @Query(value = """
            SELECT CAST(DATE_TRUNC(CAST(:unit AS VARCHAR), o.order_date AT TIME ZONE 'Asia/Ho_Chi_Minh') AS date) AS bucketDate,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(o.total_amount), 0) AS amount
            FROM public.orders o
            WHERE o.order_date >= :from
              AND o.order_date < :to
              AND UPPER(o.order_status) IN ('PROCESSING', 'COMPLETED')
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY 1
            ORDER BY bucketDate
            """, nativeQuery = true)
    List<TimeBucketRevenueProjection> getOrderTrend(
            @Param("unit") String unit,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT CAST(DATE_TRUNC(CAST(:unit AS VARCHAR), COALESCE(si.issued_at, si.issue_date) AT TIME ZONE 'Asia/Ho_Chi_Minh') AS date) AS bucketDate,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(si.total_amount), 0) AS amount
            FROM public.sales_invoices si
            JOIN public.orders o ON o.order_id = si.order_id
            WHERE UPPER(si.status) = 'ISSUED'
              AND COALESCE(si.issued_at, si.issue_date) >= :from
              AND COALESCE(si.issued_at, si.issue_date) < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY 1
            ORDER BY bucketDate
            """, nativeQuery = true)
    List<TimeBucketRevenueProjection> getInvoiceTrend(
            @Param("unit") String unit,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT CAST(DATE_TRUNC(CAST(:unit AS VARCHAR), t.transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh') AS date) AS bucketDate,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(t.amount), 0) AS amount
            FROM public.transactions t
            LEFT JOIN public.orders o ON o.order_id = t.order_id
            WHERE UPPER(t.transaction_type) = 'RECEIPT'
              AND UPPER(t.status) = 'VERIFIED'
              AND t.transaction_date >= :from
              AND t.transaction_date < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND (
                        CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                             ELSE UPPER(o.order_channel) END
                    ) = CAST(:channel AS VARCHAR)
                  ))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND UPPER(o.order_type) = CAST(:orderType AS VARCHAR)
                  ))
            GROUP BY 1
            ORDER BY bucketDate
            """, nativeQuery = true)
    List<TimeBucketRevenueProjection> getCollectedTrend(
            @Param("unit") String unit,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT CAST(DATE_TRUNC(CAST(:unit AS VARCHAR), t.transaction_date AT TIME ZONE 'Asia/Ho_Chi_Minh') AS date) AS bucketDate,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(t.amount), 0) AS amount
            FROM public.transactions t
            LEFT JOIN public.orders o ON o.order_id = t.order_id
            WHERE UPPER(t.transaction_type) = 'EXPENSE'
              AND UPPER(t.category) = 'CUSTOMER_REFUND'
              AND UPPER(t.status) = 'VERIFIED'
              AND t.transaction_date >= :from
              AND t.transaction_date < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND (
                        CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                             ELSE UPPER(o.order_channel) END
                    ) = CAST(:channel AS VARCHAR)
                  ))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR (
                    o.order_id IS NOT NULL AND UPPER(o.order_type) = CAST(:orderType AS VARCHAR)
                  ))
            GROUP BY 1
            ORDER BY bucketDate
            """, nativeQuery = true)
    List<TimeBucketRevenueProjection> getRefundTrend(
            @Param("unit") String unit,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    // ── ORDER-basis Breakdowns ───────────────────────────────────────────────

    @Query(value = """
            SELECT (CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END) AS dimensionKey,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(o.total_amount), 0) AS revenue
            FROM public.orders o
            WHERE o.order_date >= :from
              AND o.order_date < :to
              AND UPPER(o.order_status) IN ('PROCESSING', 'COMPLETED')
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY 1
            ORDER BY revenue DESC, dimensionKey ASC
            """, nativeQuery = true)
    List<DimensionRevenueProjection> getOrderRevenueByChannel(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT UPPER(o.order_type) AS dimensionKey,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(o.total_amount), 0) AS revenue
            FROM public.orders o
            WHERE o.order_date >= :from
              AND o.order_date < :to
              AND UPPER(o.order_status) IN ('PROCESSING', 'COMPLETED')
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY UPPER(o.order_type)
            ORDER BY revenue DESC, dimensionKey ASC
            """, nativeQuery = true)
    List<DimensionRevenueProjection> getOrderRevenueByOrderType(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT c.category_id AS categoryId,
                   c.category_code AS categoryCode,
                   c.category_name AS categoryName,
                   COUNT(DISTINCT o.order_id) AS documentCount,
                   COALESCE(SUM(oi.quantity), 0) AS quantitySold,
                   COALESCE(SUM(oi.line_total), 0) AS revenue
            FROM public.order_items oi
            JOIN public.orders o ON o.order_id = oi.order_id
            JOIN public.product_variants v ON v.variant_id = oi.variant_id
            JOIN public.products p ON p.product_id = v.product_id
            JOIN public.categories c ON c.category_id = p.category_id
            WHERE o.order_date >= :from
              AND o.order_date < :to
              AND UPPER(o.order_status) IN ('PROCESSING', 'COMPLETED')
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY c.category_id, c.category_code, c.category_name
            ORDER BY revenue DESC, c.category_code ASC
            """, nativeQuery = true)
    List<CategoryRevenueProjection> getOrderRevenueByCategory(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT b.brand_id AS brandId,
                   COALESCE(b.brand_code, 'UNBRANDED') AS brandCode,
                   COALESCE(b.brand_name, 'Không xác định') AS brandName,
                   COUNT(DISTINCT o.order_id) AS documentCount,
                   COALESCE(SUM(oi.quantity), 0) AS quantitySold,
                   COALESCE(SUM(oi.line_total), 0) AS revenue
            FROM public.order_items oi
            JOIN public.orders o ON o.order_id = oi.order_id
            JOIN public.product_variants v ON v.variant_id = oi.variant_id
            JOIN public.products p ON p.product_id = v.product_id
            LEFT JOIN public.brands b ON b.brand_id = p.brand_id
            WHERE o.order_date >= :from
              AND o.order_date < :to
              AND UPPER(o.order_status) IN ('PROCESSING', 'COMPLETED')
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY b.brand_id, b.brand_code, b.brand_name
            ORDER BY revenue DESC, brandCode ASC
            """, nativeQuery = true)
    List<BrandRevenueProjection> getOrderRevenueByBrand(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT v.variant_id AS variantId,
                   p.product_id AS productId,
                   v.sku AS sku,
                   p.product_name AS productName,
                   v.variant_name AS variantName,
                   v.color AS color,
                   v.size AS size,
                   c.category_name AS categoryName,
                   COALESCE(b.brand_name, 'Không xác định') AS brandName,
                   COALESCE(SUM(oi.quantity), 0) AS quantitySold,
                   COUNT(DISTINCT o.order_id) AS documentCount,
                   COALESCE(SUM(oi.line_total), 0) AS revenue
            FROM public.order_items oi
            JOIN public.orders o ON o.order_id = oi.order_id
            JOIN public.product_variants v ON v.variant_id = oi.variant_id
            JOIN public.products p ON p.product_id = v.product_id
            JOIN public.categories c ON c.category_id = p.category_id
            LEFT JOIN public.brands b ON b.brand_id = p.brand_id
            WHERE o.order_date >= :from
              AND o.order_date < :to
              AND UPPER(o.order_status) IN ('PROCESSING', 'COMPLETED')
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY v.variant_id, p.product_id, v.sku, p.product_name, v.variant_name,
                     v.color, v.size, c.category_name, b.brand_name
            ORDER BY revenue DESC, quantitySold DESC, v.sku ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<TopProductRevenueProjection> getOrderTopProducts(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType,
            @Param("limit") int limit);

    // ── INVOICE-basis Breakdowns ─────────────────────────────────────────────

    @Query(value = """
            SELECT (CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END) AS dimensionKey,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(si.total_amount), 0) AS revenue
            FROM public.sales_invoices si
            JOIN public.orders o ON o.order_id = si.order_id
            WHERE UPPER(si.status) = 'ISSUED'
              AND COALESCE(si.issued_at, si.issue_date) >= :from
              AND COALESCE(si.issued_at, si.issue_date) < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY 1
            ORDER BY revenue DESC, dimensionKey ASC
            """, nativeQuery = true)
    List<DimensionRevenueProjection> getInvoiceRevenueByChannel(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT UPPER(o.order_type) AS dimensionKey,
                   COUNT(*) AS documentCount,
                   COALESCE(SUM(si.total_amount), 0) AS revenue
            FROM public.sales_invoices si
            JOIN public.orders o ON o.order_id = si.order_id
            WHERE UPPER(si.status) = 'ISSUED'
              AND COALESCE(si.issued_at, si.issue_date) >= :from
              AND COALESCE(si.issued_at, si.issue_date) < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY UPPER(o.order_type)
            ORDER BY revenue DESC, dimensionKey ASC
            """, nativeQuery = true)
    List<DimensionRevenueProjection> getInvoiceRevenueByOrderType(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT c.category_id AS categoryId,
                   c.category_code AS categoryCode,
                   c.category_name AS categoryName,
                   COUNT(DISTINCT si.invoice_id) AS documentCount,
                   COALESCE(SUM(sii.quantity), 0) AS quantitySold,
                   COALESCE(SUM(sii.line_total), 0) AS revenue
            FROM public.sales_invoice_items sii
            JOIN public.sales_invoices si ON si.invoice_id = sii.invoice_id
            JOIN public.orders o ON o.order_id = si.order_id
            JOIN public.product_variants v ON v.variant_id = sii.variant_id
            JOIN public.products p ON p.product_id = v.product_id
            JOIN public.categories c ON c.category_id = p.category_id
            WHERE UPPER(si.status) = 'ISSUED'
              AND COALESCE(si.issued_at, si.issue_date) >= :from
              AND COALESCE(si.issued_at, si.issue_date) < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY c.category_id, c.category_code, c.category_name
            ORDER BY revenue DESC, c.category_code ASC
            """, nativeQuery = true)
    List<CategoryRevenueProjection> getInvoiceRevenueByCategory(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT b.brand_id AS brandId,
                   COALESCE(b.brand_code, 'UNBRANDED') AS brandCode,
                   COALESCE(b.brand_name, 'Không xác định') AS brandName,
                   COUNT(DISTINCT si.invoice_id) AS documentCount,
                   COALESCE(SUM(sii.quantity), 0) AS quantitySold,
                   COALESCE(SUM(sii.line_total), 0) AS revenue
            FROM public.sales_invoice_items sii
            JOIN public.sales_invoices si ON si.invoice_id = sii.invoice_id
            JOIN public.orders o ON o.order_id = si.order_id
            JOIN public.product_variants v ON v.variant_id = sii.variant_id
            JOIN public.products p ON p.product_id = v.product_id
            LEFT JOIN public.brands b ON b.brand_id = p.brand_id
            WHERE UPPER(si.status) = 'ISSUED'
              AND COALESCE(si.issued_at, si.issue_date) >= :from
              AND COALESCE(si.issued_at, si.issue_date) < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY b.brand_id, b.brand_code, b.brand_name
            ORDER BY revenue DESC, brandCode ASC
            """, nativeQuery = true)
    List<BrandRevenueProjection> getInvoiceRevenueByBrand(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType);

    @Query(value = """
            SELECT v.variant_id AS variantId,
                   p.product_id AS productId,
                   v.sku AS sku,
                   p.product_name AS productName,
                   v.variant_name AS variantName,
                   v.color AS color,
                   v.size AS size,
                   c.category_name AS categoryName,
                   COALESCE(b.brand_name, 'Không xác định') AS brandName,
                   COALESCE(SUM(sii.quantity), 0) AS quantitySold,
                   COUNT(DISTINCT si.invoice_id) AS documentCount,
                   COALESCE(SUM(sii.line_total), 0) AS revenue
            FROM public.sales_invoice_items sii
            JOIN public.sales_invoices si ON si.invoice_id = sii.invoice_id
            JOIN public.orders o ON o.order_id = si.order_id
            JOIN public.product_variants v ON v.variant_id = sii.variant_id
            JOIN public.products p ON p.product_id = v.product_id
            JOIN public.categories c ON c.category_id = p.category_id
            LEFT JOIN public.brands b ON b.brand_id = p.brand_id
            WHERE UPPER(si.status) = 'ISSUED'
              AND COALESCE(si.issued_at, si.issue_date) >= :from
              AND COALESCE(si.issued_at, si.issue_date) < :to
              AND (CAST(:channel AS VARCHAR) IS NULL OR (
                    CASE WHEN UPPER(o.order_channel) IN ('POS', 'IN_STORE', 'COUNTER') THEN 'COUNTER'
                         ELSE UPPER(o.order_channel) END
                  ) = CAST(:channel AS VARCHAR))
              AND (CAST(:orderType AS VARCHAR) IS NULL OR UPPER(o.order_type) = CAST(:orderType AS VARCHAR))
            GROUP BY v.variant_id, p.product_id, v.sku, p.product_name, v.variant_name,
                     v.color, v.size, c.category_name, b.brand_name
            ORDER BY revenue DESC, quantitySold DESC, v.sku ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<TopProductRevenueProjection> getInvoiceTopProducts(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("channel") String channel,
            @Param("orderType") String orderType,
            @Param("limit") int limit);
}
