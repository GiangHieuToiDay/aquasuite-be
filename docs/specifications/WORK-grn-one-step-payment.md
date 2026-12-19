# Phiếu chi từ phiếu nhập — xác nhận một bước

## Metadata
- Work ID: `WORK-GRN-ONE-STEP-PAYMENT`; Risk L: tiền, phân quyền, API, tính nguyên tử; Design Review: APPROVED (owner đã xác nhận phạm vi và yêu cầu triển khai một API nguyên tử).
- Chủ trì Finance; phối hợp Inventory và giao diện phiếu chi. Thay hướng tự tạo phiếu chi trong WORK-auto-goods-receipt-payment bằng thao tác trên modal hiện có.

## Mục tiêu và quy tắc
Chủ cửa hàng hoặc kế toán mở modal phiếu chi gắn phiếu nhập PO, chọn quỹ/phương thức và bấm `Xác nhận`. Hệ thống tạo phiếu `SUPPLIER_PAYMENT` trạng thái `PAID` và ghi quỹ ngay, không qua trình duyệt thủ công. Hai checkbox trình duyệt và một chạm được bỏ riêng trong luồng phiếu nhập; các loại phiếu khác giữ nguyên.

## Contract và dữ liệu
- `POST /api/v1/finance/payment-vouchers/goods-receipt/confirm-paid` nhận `CreatePaymentVoucherRequest` có `sourceGoodsReceiptId`, `voucherDate` bắt buộc và `bankReferenceNo` tùy chọn. Chỉ `SHOP_OWNER` hoặc `ACCOUNTANT` được gọi. Backend kiểm tra liên kết NCC, phiếu nhập đã xác nhận, số tiền, quỹ, phương thức và quyền; không tin dữ liệu/role từ UI.
- Không gọi chuỗi ba request create/approve/confirm: mỗi request là transaction riêng, giữa chừng lỗi có thể để lại phiếu chờ, và kế toán không thể tự duyệt hoặc duyệt vượt ngưỡng theo quy tắc cũ.
- Tạo `PAID`, trừ số dư, ghi người thực chi, liên kết phiếu nhập và mã chứng từ cùng một transaction; giữ bất biến tài chính, số dư và các chứng từ đã có. Audit phát sau commit theo cơ chế hiện tại, không phải hàng đợi bền vững; phiếu ghi nhận actor và thời gian độc lập. Không backfill lịch sử hoặc tự động tạo phiếu ngay khi nhập kho.
- Giữ khóa số tiền bằng tổng phiếu nhập như hiện tại; backend phải xác minh giá trị đó và không chấp nhận phiếu chi 0 đồng. Không thay đổi cách tính công nợ.

## Concurrency, idempotency và thất bại
- Khóa theo idempotency và phiếu nhập; bảo đảm tối đa một chứng từ liên kết còn hiệu lực theo quy tắc hiện tại. Khóa tài khoản quỹ; rollback toàn bộ nếu số dư không đủ hoặc lỗi. Retry cùng key/cùng payload trả kết quả đã hoàn tất; khác payload báo conflict.
- Bảo toàn các API duyệt cũ để xử lý phiếu đang chờ; không sửa hồ sơ lịch sử. Không thay đổi schema nếu các cột và ràng buộc hiện tại đáp ứng được; nếu không, bổ sung quyết định migration và review trước khi code.

## Verification
- Tạo phiếu từ phiếu nhập thành `PAID` bởi owner và accountant, kể cả vượt ngưỡng nếu owner chấp thuận; actor ngoài hai role bị 403.
- Thử số dư thiếu, tạo đồng thời, retry và thay payload không làm chi trùng; kiểm tra rollback và audit với PostgreSQL.
- Test modal, hiển thị lỗi, loading và bàn phím; các loại và phiếu lịch sử giữ hành vi theo phạm vi được xác nhận.

## Quyết định đã chốt
1. Chỉ áp dụng cho phiếu chi gắn phiếu nhập PO; giữ nguyên các loại phiếu khác.
2. Khóa số tiền bằng tổng phiếu nhập; không triển khai trả một phần trong phạm vi này.
3. Kế toán và chủ cửa hàng xác nhận chi ngay, kể cả trên 20 triệu; ngoại lệ này thay quy tắc yêu cầu chủ duyệt đối với luồng phiếu nhập.
