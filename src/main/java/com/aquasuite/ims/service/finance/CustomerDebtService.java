package com.aquasuite.ims.service.finance;

import com.aquasuite.ims.dto.finance.request.CreditCheckRequest;
import com.aquasuite.ims.dto.finance.request.DebtCallResultRequest;
import com.aquasuite.ims.dto.finance.request.DebtReminderRequest;
import com.aquasuite.ims.dto.finance.request.ReasonRequest;
import com.aquasuite.ims.dto.finance.response.StatementDocument;
import com.aquasuite.ims.dto.finance.response.*;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Các thao tác kiểm tra tín dụng, theo dõi công nợ và xử lý thông báo cho khách
 * hàng.
 */
public interface CustomerDebtService {
    /**
     * Khóa theo khách và chặn tạo đơn nếu khách đang ở trạng thái BLOCKED.
     * 
     * @param customerId mã khách cần kiểm tra
     */
    void requireCustomerOrderAllowed(UUID customerId);

    /** Tìm danh sách công nợ theo điều kiện lọc và phân trang. */
    CustomerDebtPageResponse list(String keyword, String customerType, String debtStatus,
            String sortBy, String direction, int page, int size);

    /** Tính thống kê tổng quan công nợ. */
    DebtDashboardStatsResponse stats();

    /**
     * Tính thống kê công nợ và danh sách khách nợ quá hạn lớn nhất trong một lần đọc dữ liệu.
     *
     * @param topOverdueLimit số khách quá hạn tối đa cần trả về, sắp theo số dư quá hạn giảm dần
     */
    DebtOverviewResponse overview(int topOverdueLimit);

    /** Xem đơn, hóa đơn và khoản thu trong chi tiết công nợ của một khách. */
    CustomerDebtDetailResponse detail(UUID customerId);

    /** Khách hàng tự xem snapshot công nợ đã giới hạn dữ liệu của chính mình. */
    CustomerDebtSelfServiceResponse myDebtDetail(UUID userId);

    /**
     * Trả về snapshot tín dụng tối thiểu cho luồng tạo đơn; không lộ chứng từ,
     * lịch sử nhắc nợ hay audit của màn quản lý công nợ.
     */
    CustomerCreditSummaryResponse creditSummary(UUID customerId);

    /** Xem tình trạng chặn tín dụng của khách. */
    BlacklistStatusResponse blacklistStatus(UUID customerId);

    /**
     * Kiểm tra kênh bán, kỳ hạn, công nợ và hạn mức cho giá trị đơn dự kiến.
     * 
     * @param customerId mã khách cần kiểm tra
     * @param request    kênh bán và số tiền đơn dự kiến
     * @return quyết định và thông tin tín dụng của khách
     */
    CreditCheckResponse checkCredit(UUID customerId, CreditCheckRequest request);

    /**
     * Ghi nhận phê duyệt ngoại lệ tín dụng cho một đơn theo điều kiện nghiệp vụ.
     */
    void approveOverride(UUID orderId, ReasonRequest request, UUID actorId);

    /** Gửi hoặc ghi nhận yêu cầu nhắc công nợ. */
    DebtReminderResponse sendReminder(UUID customerId, DebtReminderRequest request, UUID actorId);

    /** Ghi nhận kết quả cuộc gọi nhắc công nợ. */
    void saveCallResult(UUID customerId, DebtCallResultRequest request, UUID actorId);

    /** Tạo bản sao kê công nợ nội bộ. */
    StatementDocument exportStatement(UUID customerId, UUID actorId);

    /** Xuất PDF Biên bản đối chiếu và xác nhận công nợ phải thu khách hàng (UC-13.7). */
    default StatementDocument exportReconciliationMinutes(UUID customerId, LocalDate from, LocalDate to, UUID actorId) {
        throw new UnsupportedOperationException("Not implemented");
    }

    /** Gửi sao kê công nợ qua email và trả kết quả thực hiện. */
    StatementEmailResponse emailStatement(UUID customerId, UUID actorId);

    /** Chặn khách tạo đơn và ghi nhận lý do. */
    void block(UUID customerId, ReasonRequest request, UUID actorId);

    /** Khôi phục trạng thái khách và ghi nhận lý do. */
    void restore(UUID customerId, ReasonRequest request, UUID actorId);
}
