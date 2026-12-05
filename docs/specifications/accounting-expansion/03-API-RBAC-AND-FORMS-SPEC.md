# 03 — REST API Contracts, RBAC Matrix & Official Vietnamese Accounting Forms

> Mọi REST endpoint trả về `ApiResponse<T>` (hoặc binary `.xlsx` / `.pdf` với `Content-Disposition: attachment` cho xuất file). Mã lỗi nghiệp vụ riêng đặt trong `com.aquasuite.ims.exception.finance` và `com.aquasuite.ims.exception.sales`.

---

## 1. Danh mục REST API theo từng UC

### 1.1. UC-26 — Sổ quỹ, Đề nghị thanh toán & Phiếu chi (`/api/v1/finance`)
| HTTP | URI | Roles | Mô tả |
|---|---|---|---|
| `GET` | `/cash-accounts` | `ACCOUNTANT`, `SHOP_OWNER` | Danh sách Quỹ tiền mặt (`S07-DN`) & TK Ngân hàng (`S08-DN`) kèm số dư thực tế |
| `POST` | `/cash-accounts` | `SHOP_OWNER` | Tạo thêm tài khoản ngân hàng / quỹ |
| `PATCH` | `/cash-accounts/{id}` | `SHOP_OWNER` | Cập nhật thông tin ngân hàng, ngưỡng cảnh báo tồn quỹ tối thiểu |
| `GET` | `/cash-accounts/{id}/ledger` | `ACCOUNTANT`, `SHOP_OWNER` | Sổ chi tiết quỹ tiền mặt (`S07-DN`) / tiền gửi (`S08-DN`) theo kỳ (gộp thu `VERIFIED` + chi `PAID`) |
| `GET` | `/payment-vouchers` | `ACCOUNTANT`, `SHOP_OWNER` | Phân trang & lọc phiếu chi (theo `status`, `voucherCategory`, `cashAccountId`, `isPnlCounted`, `keyword`, `from`, `to`) |
| `GET` | `/payment-vouchers/stats` | `ACCOUNTANT`, `SHOP_OWNER` | KPI: Chờ duyệt, Đã duyệt chờ chi, Chi trong kỳ, Hoàn tiền khách đang chờ |
| `GET` | `/payment-vouchers/refund-candidates` | `ACCOUNTANT`, `SHOP_OWNER` | Tự động liệt kê các bản ghi `transactions` (`EXPENSE`/`CUSTOMER_REFUND`/`PENDING`) từ UC-11.8/11.9 & UC-11.4 chưa lập phiếu chi |
| `GET` | `/payment-vouchers/{id}` | `ACCOUNTANT`, `SHOP_OWNER` | Chi tiết phiếu chi + danh sách hóa đơn NCC được phân bổ + thông tin in `05-TT` / `02-TT` / `UNC` |
| `POST` | `/payment-vouchers` | `ACCOUNTANT`, `SHOP_OWNER` | Tạo phiếu nháp (`DRAFT`) hoặc gửi duyệt ngay (`PENDING_APPROVAL`), bắt buộc `idempotencyKey` |
| `PUT` | `/payment-vouchers/{id}` | `ACCOUNTANT`, `SHOP_OWNER` | Sửa phiếu ở trạng thái `DRAFT` |
| `POST` | `/payment-vouchers/{id}/submit` | `ACCOUNTANT`, `SHOP_OWNER` | Trình duyệt (`DRAFT -> PENDING_APPROVAL`) |
| `POST` | `/payment-vouchers/{id}/approve` | `ACCOUNTANT` (`<= 20tr`), `SHOP_OWNER` (mọi mức, **bắt buộc nếu `> 20tr`**) | Phê duyệt phiếu chi (`PENDING_APPROVAL -> APPROVED`); **chặn người lập tự duyệt phiếu do mình tạo** (trừ `SHOP_OWNER` khi là chủ duy nhất) |
| `POST` | `/payment-vouchers/{id}/reject` | `ACCOUNTANT`, `SHOP_OWNER` | Từ chối duyệt (`REJECTED`, bắt buộc lý do) |
| `POST` | `/payment-vouchers/{id}/confirm-paid` | `ACCOUNTANT`, `SHOP_OWNER` | Xác nhận đã thực chi (`APPROVED -> PAID`): trừ số dư `cash_accounts`, cập nhật công nợ NCC hoặc chuyển `Transaction` hoàn tiền sang `VERIFIED` + ghi `PaymentReceiptRefundSettlement` |
| `POST` | `/payment-vouchers/{id}/void` | `SHOP_OWNER` | Hủy/Đảo bút toán phiếu đã chi (`PAID -> VOIDED`, bắt buộc lý do, hoàn trả số dư quỹ & mở lại công nợ, lưu vết bất biến) |

### 1.2. UC-27 — Công nợ Phải trả NCC & Đối chiếu 3 chiều (`/api/v1/finance/payables`)
| HTTP | URI | Roles | Mô tả |
|---|---|---|---|
| `GET` | `/suppliers` | `ACCOUNTANT`, `SHOP_OWNER` | Tổng hợp công nợ theo từng NCC (đọc `suppliers` + `supplier_finance_profiles` + tổng nợ/quá hạn) |
| `PUT` | `/suppliers/{supplierId}/finance-profile` | `ACCOUNTANT`, `SHOP_OWNER` | Cập nhật STK ngân hàng, ngân hàng, chủ TK, kỳ hạn nợ mặc định cho NCC (lưu vào `supplier_finance_profiles`) |
| `GET` | `/suppliers/{supplierId}/reconciliation-minutes.pdf` | `ACCOUNTANT`, `SHOP_OWNER` | Xuất PDF **Biên bản đối chiếu & xác nhận công nợ phải trả** với NCC |
| `GET` | `/supplier-invoices` | `ACCOUNTANT`, `SHOP_OWNER` | Danh sách Hóa đơn đầu vào NCC (lọc theo `supplierId`, `matchingStatus`, `paymentStatus`, quá hạn) |
| `GET` | `/supplier-invoices/po-candidates` | `ACCOUNTANT`, `SHOP_OWNER` | Gợi ý các `PurchaseOrder` (`CONFIRMED`/`PARTIALLY_RECEIVED`/`RECEIVED`) và các `GoodsReceipt` thuộc PO để ghép tự động |
| `POST` | `/supplier-invoices` | `ACCOUNTANT`, `SHOP_OWNER` | Nhập Hóa đơn NCC + tự động chạy **Đối chiếu 3 chiều (`PO ↔ GRN ↔ Invoice`)** + chặn trùng số hóa đơn |
| `GET` | `/supplier-invoices/{id}` | `ACCOUNTANT`, `SHOP_OWNER` | Xem chi tiết Hóa đơn NCC và bảng so sánh từng dòng 3 chiều (`PO` vs `GRN` vs `Invoice`) |
| `POST` | `/supplier-invoices/{id}/re-evaluate-matching` | `ACCOUNTANT`, `SHOP_OWNER` | Chạy lại đối chiếu 3 chiều khi có thêm đợt nhập kho (`GRN`) mới |
| `POST` | `/supplier-invoices/{id}/approve-discrepancy` | `SHOP_OWNER` | Chủ cửa hàng phê duyệt ngoại lệ chênh lệch có lý do giải trình để cho phép thanh toán |
| `POST` | `/supplier-invoices/propose-payment-voucher` | `ACCOUNTANT`, `SHOP_OWNER` | Đề xuất tạo nhanh `PaymentVoucher` (`05-TT`) trả tiền NCC theo **FIFO** hoặc **đích danh từng hóa đơn** (hỗ trợ chiết khấu thanh toán) |

### 1.3. UC-27.1 — Accounting Dashboard & Task Center (`/api/v1/finance`)
| HTTP | URI | Roles | Mô tả |
|---|---|---|---|
| `GET` | `/dashboard/overview` | `ACCOUNTANT`, `SHOP_OWNER` | Tổng quan Tiền mặt, Ngân hàng, Tổng tài sản tiền, Phải thu (AR), Phải trả (AP), Doanh thu, Chi phí hoạt động, Lợi nhuận tạm tính |
| `GET` | `/dashboard/cashflow` | `ACCOUNTANT`, `SHOP_OWNER` | Biểu đồ & bảng Dòng tiền Thu – Chi – Thuần theo Ngày / Tuần / Tháng / Quý / Năm |
| `GET` | `/task-center` | `ACCOUNTANT`, `SHOP_OWNER` | **Trung tâm công việc Kế toán**: đếm & trả danh sách chứng từ cần xử lý ngay (Phiếu chi chờ duyệt, Hoàn tiền chờ chi, Hóa đơn NCC lệch 3 chiều, Nợ NCC sắp/quá hạn, Chuyển khoản khách chờ xác minh, Phiếu thu chờ phân bổ, HĐĐT lỗi/chờ gắn) |

### 1.4. UC-24 — Báo cáo Tài chính & Xuất Excel/PDF (`/api/v1/finance/reports` & mở rộng `customer-debts`)
| HTTP | URI | Roles | Mô tả |
|---|---|---|---|
| `GET` | `/revenue` | `ACCOUNTANT`, `SHOP_OWNER` | Báo cáo doanh thu theo thời gian, danh mục, thương hiệu, SKU, nhân viên bán, kênh bán |
| `GET` | `/pnl` | `ACCOUNTANT`, `SHOP_OWNER` | Báo cáo Lãi/Lỗ chuẩn **`B02-DN` / `B02-DNN`** (kỳ này vs kỳ trước, tỷ trọng %) |
| `GET` | `/pnl/drilldown` | `ACCOUNTANT`, `SHOP_OWNER` | Drill-down danh sách đơn hàng / hóa đơn / phiếu chi cấu thành từng chỉ tiêu trên P&L |
| `GET` | `/debt-aging` | `ACCOUNTANT`, `SHOP_OWNER` | Phân tích Tuổi nợ Phải thu (`AR`) & Phải trả (`AP`) theo các dải: `Trong hạn`, `1–30`, `31–60`, `61–90`, `>90` ngày |
| `GET` | `/inventory-valuation` | `ACCOUNTANT`, `SHOP_OWNER` | Báo cáo Định giá tồn kho theo kho, danh mục, thương hiệu, SKU (`on_hand_qty × cost_price`) |
| `GET` | `/export/excel` | `ACCOUNTANT`, `SHOP_OWNER` | Xuất `.xlsx` chuẩn định dạng cho bất kỳ báo cáo nào ở trên (`type=REVENUE|PNL|AR_AGING|AP_AGING|INVENTORY`) |
| `GET` | `/export/pdf` | `ACCOUNTANT`, `SHOP_OWNER` | Xuất `.pdf` (OpenPDF) cho Báo cáo `B02-DNN`, Tuổi nợ, Định giá tồn kho |
| `GET` | `/api/v1/finance/customer-debts/{customerId}/reconciliation-minutes.pdf` | `ACCOUNTANT`, `SHOP_OWNER` | *(Đồng bộ UC-13.7)* Xuất PDF **Biên bản đối chiếu & xác nhận công nợ khách hàng** |

### 1.5. UC-28 — Adapter Hóa đơn điện tử & Xử lý sai sót (`/api/v1/sales/invoices`)
*(Giữ nguyên toàn bộ các endpoint cũ; chỉ bổ sung thêm)*:
| HTTP | URI | Roles | Mô tả |
|---|---|---|---|
| `POST` | `/{invoiceId}/einvoice/issue` | `ACCOUNTANT` | Phát hành HĐĐT qua `ElectronicInvoiceProviderAdapter` (idempotent, lưu log) |
| `POST` | `/{invoiceId}/einvoice/send-email` | `ACCOUNTANT`, `SHOP_OWNER` | Gửi thông tin & bản thể hiện HĐĐT qua Email cho khách hàng |
| `POST` | `/{invoiceId}/einvoice/notice-04ss` | `ACCOUNTANT` | Lập **Thông báo HĐĐT có sai sót (`Mẫu 04/SS-HĐĐT`)** cho trường hợp sai tên/địa chỉ người mua (không lập lại hóa đơn) |
| `POST` | `/{invoiceId}/einvoice/adjust-or-replace` | `ACCOUNTANT` | Lưu **Biên bản thỏa thuận sai sót** và tạo/liên kết **Hóa đơn Điều chỉnh (+/-)** hoặc **Hóa đơn Thay thế** đúng chuẩn NĐ 70/2025/NĐ-CP *(từ chối mọi yêu cầu "hủy" HĐĐT đã ký số)* |
| `GET` | `/{invoiceId}/einvoice/history` | `ACCOUNTANT`, `SHOP_OWNER` | Lịch sử tích hợp, thông báo `04/SS-HĐĐT` và chuỗi hóa đơn gốc ↔ điều chỉnh/thay thế |

---

## 2. Ma trận Phân quyền (RBAC Matrix)

| Nghiệp vụ | `ACCOUNTANT` | `SHOP_OWNER` | `SALES_STAFF` / `SHIPPER` / `CUSTOMER` |
|---|---|---|---|
| Xem Dashboard Kế toán, Task Center, Sổ quỹ, AP, Báo cáo P&L / Tuổi nợ / Định giá kho | **Cho phép** | **Cho phép** | Từ chối (`403 AUTH_002`) |
| Lập Đề nghị chi (`05-TT`), Phiếu chi (`02-TT` / `UNC`), Nhập Hóa đơn NCC | **Cho phép** | **Cho phép** | Từ chối |
| Duyệt Phiếu chi `<= 20.000.000 VNĐ` | **Cho phép** *(không được tự duyệt phiếu do chính mình tạo)* | **Cho phép** | Từ chối |
| Duyệt Phiếu chi **`> 20.000.000 VNĐ`** | **Từ chối (Bắt buộc Owner)** | **Cho phép** | Từ chối |
| Duyệt ngoại lệ lệch 3 chiều (`MISMATCHED`) hoặc Đảo phiếu đã chi (`VOIDED`) | Từ chối | **Cho phép** | Từ chối |
| Xác nhận thực chi (`PAID`), Phát hành HĐĐT, Lập `04/SS-HĐĐT`, Điều chỉnh/Thay thế HĐĐT | **Cho phép** | Chỉ xem / Gửi email *(tách quyền kiểm soát)* | Từ chối |

---

## 3. Đặc tả Chi tiết Bộ Biểu mẫu Pháp lý Chuẩn Việt Nam

1. **`Mẫu số 01-TT` (Phiếu thu) & `Mẫu số 02-TT` (Phiếu chi)** *(Thông tư 99/2025/TT-BTC & Thông tư 133/2016/TT-BTC)*:
   - Header trái: Tên đơn vị, Địa chỉ, MST. Header phải: `Mẫu số 01-TT` / `02-TT` + dòng căn cứ thông tư.
   - Thông tin định danh: Ngày/tháng/năm, Quyển số, Số phiếu, Định khoản `Nợ TK ... / Có TK ...`.
   - Nội dung: Họ tên người nộp/nhận tiền, Địa chỉ, Lý do nộp/chi, Số tiền bằng số (`VND`), **Số tiền viết bằng chữ tiếng Việt chuẩn**, Kèm theo `... chứng từ gốc`.
   - Chân ký 5 cột: **Giám đốc**, **Kế toán trưởng**, **Người lập phiếu**, **Người nộp/nhận tiền**, **Thủ quỹ** + dòng xác nhận `Đã nhận đủ số tiền (viết bằng chữ): ...`.
2. **`Mẫu số 05-TT` (Giấy đề nghị thanh toán)**: Kính gửi Giám đốc & Kế toán trưởng, Người đề nghị, Bộ phận, Nội dung thanh toán, Số tiền bằng số/chữ, Phương thức nhận (Tiền mặt / Chuyển khoản STK...), Danh mục hóa đơn/chứng từ gốc kèm theo, 3 chữ ký (Người đề nghị, Kế toán trưởng, Người duyệt).
3. **`Ủy nhiệm chi (Payment Order - UNC)`**: Ngày lập, Số UNC, Đơn vị trả tiền (Tên, STK, Ngân hàng), Đơn vị thụ hưởng (Tên NCC/Khách, STK, Ngân hàng), Số tiền bằng số/chữ, Nội dung thanh toán, Ký tên Kế toán trưởng & Chủ tài khoản.
4. **`Biên bản đối chiếu và xác nhận công nợ` (PDF - cho cả AR & AP)**: Căn cứ hợp đồng/đơn hàng, thông tin Bên A (Cửa hàng) & Bên B (Khách hàng/NCC), Kỳ đối chiếu, Số dư đầu kỳ, Phát sinh tăng trong kỳ (bảng hóa đơn), Phát sinh giảm/thanh toán trong kỳ (bảng phiếu thu/chi), Số dư cuối kỳ xác nhận bằng số & chữ, Đại diện hai bên ký đóng dấu.
5. **`Mẫu số 04/SS-HĐĐT` & Dòng chữ pháp lý Điều chỉnh / Thay thế** *(NĐ 70/2025/NĐ-CP & TT 32/2025/TT-BTC)*:
   - Thông báo `04/SS-HĐĐT`: Kính gửi Cơ quan thuế, Tên & MST người nộp thuế, Bảng danh sách HĐĐT có sai sót (Ký hiệu, Số HĐ, Ngày lập, Loại áp dụng: Thông báo/Giải trình, Lý do).
   - Hóa đơn điều chỉnh tự động sinh dòng chữ pháp lý: `"Điều chỉnh cho hóa đơn Mẫu số ... ký hiệu ... số ... ngày ... tháng ... năm ..."` (kèm Biên bản thỏa thuận số ...).
   - Hóa đơn thay thế tự động sinh dòng chữ pháp lý: `"Thay thế cho hóa đơn Mẫu số ... ký hiệu ... số ... ngày ... tháng ... năm ..."` (kèm Biên bản thỏa thuận số ...).
6. **`Mẫu số B02-DN` / `B02-DNN` (Báo cáo Kết quả Hoạt động Kinh doanh)**:
   - Chỉ tiêu chuẩn: `(01)` Doanh thu bán hàng và cung cấp dịch vụ → `(02)` Các khoản giảm trừ doanh thu (chiết khấu thương mại, giảm giá/trả lại) → `(10)` Doanh thu thuần `(10 = 01 - 02)` → `(11)` Giá vốn hàng bán → `(20)` Lợi nhuận gộp `(20 = 10 - 11)` → `(21)` Doanh thu tài chính (chiết khấu thanh toán được hưởng) → `(24)` Chi phí quản lý kinh doanh / bán hàng (tổng các phiếu chi `PAID` có `is_pnl_counted = true`) → `(30)` Lợi nhuận thuần từ hoạt động kinh doanh. *(Ghi chú rõ chỉ tiêu Thuế TNDN để = 0 / tạm tính nếu chưa nhập bút toán thuế cuối kỳ, tuyệt đối không bịa số).*
