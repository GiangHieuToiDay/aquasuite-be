package com.aquasuite.ims.util;

/**
 * Thông tin nhận diện chuẩn dùng cho hóa đơn, phiếu thu/chi, sao kê và biên bản đối chiếu của cửa hàng.
 */
public final class StoreDocumentProfile {

    public static final String STORE_NAME = "NPP THÁM VÂN";
    public static final String SPECIALTY_LINE_1 = "Chuyên: Thiết bị vệ sinh - Đèn cảnh - Đèn trang trí nội thất";
    public static final String SPECIALTY_LINE_2 = "Vật tư ngành nước - Đồ điện gia dụng - Khóa cửa gỗ các loại";
    public static final String STORE_ADDRESS = "Phố Mới Thanh Hoài - P. Trí Quả - T. Bắc Ninh";
    public static final String STORE_PHONES = "0942943229 - 0368179828";
    public static final String STORE_ADDRESS_AND_PHONES = STORE_ADDRESS + " | ĐT: " + STORE_PHONES;
    public static final String INVOICE_PAYMENT_NOTICE = "QUÝ KHÁCH VUI LÒNG THANH TOÁN NGAY SAU KHI NHẬN HÀNG";

    private StoreDocumentProfile() {
    }
}
