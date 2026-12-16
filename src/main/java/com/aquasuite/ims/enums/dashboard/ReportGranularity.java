package com.aquasuite.ims.enums.dashboard;

/** Độ phân giải thời gian cho chuỗi xu hướng trong báo cáo kinh doanh. */
public enum ReportGranularity {
    DAY("day"),
    WEEK("week"),
    MONTH("month");

    private final String postgresUnit;

    ReportGranularity(String postgresUnit) {
        this.postgresUnit = postgresUnit;
    }

    /** Tên đơn vị truyền vào hàm {@code DATE_TRUNC} của PostgreSQL. */
    public String postgresUnit() {
        return postgresUnit;
    }
}
