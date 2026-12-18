package com.aquasuite.ims.enums.sales;

/** Loại chứng từ hóa đơn bán hàng (khác với status DRAFT/ISSUED). */
public enum SalesInvoiceType {
    STORE,
    PROJECT,
    /** Chứng từ cửa hàng thay thế nội bộ, không phải kết quả thay thế HĐĐT. */
    INTERNAL_REPLACEMENT
}

