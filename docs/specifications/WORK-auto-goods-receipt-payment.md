# Nhập kho và thanh toán một phần cho nhà cung cấp

> SUPERSEDED: Owner đã chọn chỉ tạo và xác nhận chi khi sử dụng modal phiếu chi gắn phiếu nhập PO, với số tiền bằng tổng phiếu nhập. Xem [WORK-grn-one-step-payment](WORK-grn-one-step-payment.md). Đặc tả dưới đây không phải phạm vi triển khai hiện tại.

## Metadata

- Work ID: `WORK-AUTO-GR-PAYMENT`
- Owner: project owner; modules: inventory, purchasing, finance
- Risk: L (tiền, tồn kho, quyền, concurrency, API và liên domain)
- Design Review: PENDING

## 1. Mục tiêu và phạm vi

Khi xác nhận nhập kho theo PO, ghi nhận số tiền thực trả và phần còn nợ. Nếu thực trả lớn hơn 0, tạo chứng từ chi đã thực chi gắn phiếu nhập trong cùng giao dịch; không qua duyệt phiếu riêng. Không thay đổi các phiếu nhập và phiếu chi lịch sử. Không mặc định tiền hàng đã thanh toán toàn bộ.

## 2. Actors và security

Người thực hiện phải có quyền nhập kho và quyền xác nhận thực chi tương ứng; server kiểm tra quyền, không tin actor client. Việc bỏ duyệt phiếu chi NCC là ngoại lệ chỉ cho luồng nhập kho này, bao gồm khoản trên ngưỡng duyệt hiện tại; cần owner xác nhận rõ. Các loại phiếu chi khác giữ workflow cũ.

## 3. Quy tắc nghiệp vụ

1. Giá trị nhập tính từ số lượng được chấp nhận và giá PO do server tính. Người dùng nhập số tiền thực trả từ 0 đến số dư đủ điều kiện sau đối chiếu khoản trả trước, cùng phương thức và tài khoản nguồn khi có thực chi.
2. Với số tiền dương, ghi một phiếu chi `SUPPLIER_PAYMENT` trạng thái `PAID` cho đúng số tiền đó; ghi người chi, thời gian và tài khoản, trừ quỹ theo kiểm tra hiện hành. Với số tiền 0, không tạo phiếu chi 0 đồng; ghi nhận nghĩa vụ còn lại theo mô hình công nợ được duyệt.
3. Phần chưa trả phải xuất hiện trong công nợ NCC; không cộng trùng giá trị phiếu nhập, hóa đơn NCC hoặc khoản đã thanh toán. Trả sau phải có đường thanh toán và đối soát; không xem `PAID` là thanh toán đủ cả PO.
4. Nhập từng đợt chỉ tạo tối đa một chứng từ chi ban đầu cho đợt đó. Thử lại cùng khóa và cùng nội dung trả kết quả cũ; khác nội dung bị từ chối. Lịch sử không tự sửa hoặc hoàn tiền.

## 4. Dữ liệu và migration

Không thay đổi lịch sử tự động. Thiết kế lưu nguồn nghĩa vụ phải trả, phân bổ trả trước, thanh toán phần còn lại và liên kết với hóa đơn NCC cần được xác minh với implementation hiện tại trước khi chốt schema. Mọi migration chỉ tiến tới; không chạy migration trên DB ứng dụng trong giai đoạn thiết kế.

## 5. Contracts

Đề xuất mở rộng request nhập kho bằng số tiền thực trả, phương thức, tài khoản quỹ và thông tin chứng từ cần thiết; response trả phiếu nhập, mã chi nếu có, tiền đã trả và dư nợ. Phải chốt tương thích với client cũ: không được ngầm coi request cũ là đã chi hoặc tự lấy tiền từ quỹ. Inventory gọi contract nội bộ Finance có actor được xác thực và tham gia cùng transaction; không dùng event AFTER_COMMIT cho ghi tiền nguyên tử.

## 6. Concurrency và failure safety

Khóa idempotency, PO, các dòng hàng và tài khoản theo thứ tự thống nhất với Finance; khóa, chống trùng và phép trừ quỹ nằm cùng transaction. Nếu kiểm tra quyền, số dư, số tiền hay ghi chứng từ thất bại, toàn bộ phiếu nhập, tồn kho, PO và chi tiền rollback. Khóa idempotency phải bao gồm payload thanh toán và vẫn cho phép replay các request cũ đúng cách.

## 7. Acceptance criteria và verification

- AC01: nhập một phần tiền tạo phiếu nhập, phiếu chi PAID đúng số và công nợ đúng phần còn lại; nhập đủ và nhập 0 có kết quả đúng.
- AC02: thiếu quyền, số tiền không hợp lệ, số dư không đủ hoặc lỗi Finance không để lại thay đổi một phần.
- AC03: retry và concurrent requests không nhân đôi tồn hoặc phiếu chi; tránh deadlock với các luồng khác.
- AC04: đối chiếu công nợ với trả trước, hóa đơn NCC và thanh toán sau không tính trùng; dữ liệu cũ nguyên vẹn.
- AC05: kiểm thử PostgreSQL thực tế, RBAC, contract và giao diện, bao gồm số tiền lẻ và nhập nhiều đợt.

## 8. Quyết định còn mở trước Design Review

- Xác định nguồn sự thật công nợ và cách đối chiếu với hóa đơn NCC, trả trước và thanh toán phần còn lại; không giả định đã có hỗ trợ.
- Chốt chính sách tương thích request nhập kho cũ và vai trò được tự thực chi, đặc biệt khi vượt 20 triệu.
- Xác nhận 0 đồng có được phép khi nhập kho; xử lý chiết khấu, thuế và trả trước theo giá trị nào.
