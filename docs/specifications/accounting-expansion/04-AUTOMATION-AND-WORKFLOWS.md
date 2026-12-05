# 04 — Automation Rules, Financial Formulas & Multi-Agent Wave Plan

---

## 1. Bốn Mức Kiểm soát Tự động hóa (Automation Control Tiers)

| Mức độ | Ý nghĩa | Các nghiệp vụ áp dụng trong AquaSuite |
|---|---|---|
| **AUTO** | Hệ thống tự động tính toán, ghép nối và cảnh báo ngay khi có sự kiện dữ liệu hợp lệ | • Tự tìm `PurchaseOrder` & các `GoodsReceipt` (`CONFIRMED`) của NCC khi nhập Hóa đơn đầu vào.<br>• Tự chạy thuật toán **3-Way Matching (`PO ↔ GRN ↔ Invoice`)** và phát hiện hóa đơn trùng số.<br>• Tự liệt kê các khoản chờ hoàn tiền từ UC-11.8/11.9 & UC-11.4 vào danh sách Đề nghị hoàn tiền.<br>• Tự phân bổ số tiền trả NCC theo **FIFO** (hóa đơn đến hạn sớm nhất trước) khi Kế toán nhập tổng tiền trả.<br>• Tự cộng/trừ số dư `cash_accounts`, cập nhật công nợ AP, mở khóa hoàn tiền `OrderModificationRequest` và làm mới Dashboard/P&L ngay khi phiếu chi xác nhận `PAID`. |
| **REVIEW** | Hệ thống đề xuất sẵn dữ liệu, Kế toán kiểm tra trước khi xác nhận | • Rà soát đề nghị lập phiếu chi từ các hóa đơn NCC sắp/đến hạn.<br>• Rà soát dòng sai lệch giá/số lượng trong bảng đối chiếu 3 chiều.<br>• Rà soát nội dung Thông báo `04/SS-HĐĐT` và dòng chữ pháp lý Điều chỉnh/Thay thế HĐĐT. |
| **APPROVAL** | Bắt buộc người có thẩm quyền phê duyệt (không thể bỏ qua bằng automation) | • Phiếu chi **`> 20.000.000 VNĐ`**: bắt buộc `SHOP_OWNER` phê duyệt.<br>• Phiếu chi `<= 20.000.000 VNĐ`: người phê duyệt phải khác người lập phiếu (`approvedBy != createdBy`, trừ khi `SHOP_OWNER` tự lập & duyệt).<br>• Hóa đơn NCC có trạng thái `MISMATCHED` hoặc `PENDING_REVIEW`: **chặn tạo phiếu chi thanh toán** cho đến khi được xử lý đúng hoặc có `SHOP_OWNER` duyệt ngoại lệ giải trình. |
| **MANUAL** | Thao tác thực tế ngoài đời thực do nhân viên xác nhận | • Đếm tiền mặt xuất quỹ / thực hiện lệnh chuyển khoản ngân hàng và bấm **Xác nhận đã chi (`confirm-paid`)**.<br>• Nhập thông tin Biên bản thỏa thuận sai sót đã ký với khách hàng B2B. |

---

## 2. Thuật toán Nghiệp vụ Cốt lõi

### 2.1. Thuật toán Đối chiếu 3 chiều (`PO ↔ GRN ↔ Supplier Invoice`)
Với một Hóa đơn NCC gắn với `PurchaseOrder` và tập các `GoodsReceipt` (`status = 'CONFIRMED'`):
1. Với mỗi dòng SKU (`variantId`) trên hóa đơn:
   - `poQty` = `PurchaseOrderItem.quantityOrdered`, `poUnitCost` = `PurchaseOrderItem.unitCost`.
   - `grnQty` = Tổng `GoodsReceiptItem.quantity` của các phiếu nhập kho đã xác nhận liên kết (trừ đi số lượng đã được lên hóa đơn ở các `SupplierInvoice` `CONFIRMED` trước đó của cùng PO).
   - So sánh:
     - Nếu `invoicedQty > grnQty`: `QTY_MISMATCH` (Hóa đơn xuất vượt số lượng thực nhận khả dụng).
     - Nếu `|invoicedUnitCost - poUnitCost| > 0` (hoặc khác đơn giá thỏa thuận trên PO): `PRICE_MISMATCH`.
     - Ngược lại (`invoicedQty == grnQty` và `invoicedUnitCost == poUnitCost`): `MATCHED`.
2. Tổng hợp trạng thái toàn hóa đơn (`matching_status`):
   - Nếu bất kỳ dòng nào `QTY_MISMATCH` hoặc `PRICE_MISMATCH`, hoặc chưa có `GRN` xác nhận nào: **`MISMATCHED`**.
   - Nếu tất cả các dòng đều hợp lệ về đơn giá và `invoicedQty <= grnQty`, nhưng tổng số lượng hóa đơn nhỏ hơn tổng số lượng PO/GRN (hóa đơn từng phần): **`PARTIALLY_MATCHED`** *(được phép thanh toán phần đã khớp)*.
   - Nếu khớp 100% số lượng và đơn giá: **`MATCHED`**.
3. **Phân bổ Chi phí Mua hàng (Landed Cost)**:
   - Nếu hóa đơn có `landedCostAmount > 0` (vận chuyển/bốc xếp), tự động phân bổ theo tỷ trọng giá trị hàng (`lineSubtotal / goodsSubtotal × landedCostAmount`, dòng cuối nhận phần dư làm tròn `HALF_UP` 2 chữ số thập phân để tổng phân bổ khớp tuyệt đối 100%).

### 2.2. Quy tắc Sổ quỹ & Báo cáo P&L (`is_pnl_counted`)
- **Mặc định tự động cho `is_pnl_counted` khi chọn `voucherCategory`** (Kế toán có thể xem rõ trên form):
  - `OPERATING_EXPENSE` (chi phí thuê mặt bằng, điện nước, lương, tiếp thị, văn phòng): `is_pnl_counted = true` (`TK Nợ 641/642`).
  - `FREIGHT_LANDED_COST` (chi phí vận chuyển bán hàng giao khách): `is_pnl_counted = true` (`TK Nợ 641`); nếu là vận chuyển nhập hàng đã gộp vào hóa đơn NCC thì gắn `SUPPLIER_PAYMENT` (`is_pnl_counted = false` để không tính trùng 2 lần vào chi phí).
  - `PETTY_CASH`: mặc định `is_pnl_counted = true` (cho phép bỏ tick nếu là tạm ứng hoàn lại).
  - `SUPPLIER_PAYMENT` (`TK Nợ 331`), `CUSTOMER_REFUND` (`TK Nợ 131`), `INTERNAL_TRANSFER` (`TK Nợ 111/112`): **khóa cứng `is_pnl_counted = false`** để bảo vệ tuyệt đối tính đúng đắn của Báo cáo Lãi/Lỗ (`B02-DNN`).

### 2.3. Công thức P&L & Định giá Tồn kho (UC-24)
- **Doanh thu bán hàng gộp `(01)`**: Tổng `(subtotal + shippingFee)` của các đơn hàng đã xác nhận/hoàn tất (`orderStatus IN ('PROCESSING', 'COMPLETED')` — hoặc lọc theo hóa đơn đã phát hành tùy chế độ xem kế toán/quản trị).
- **Giảm trừ doanh thu `(02)`**: Tổng `discountAmount` trên đơn/hóa đơn + phần giảm trừ/hoàn trả từ các yêu cầu đổi/hủy đã duyệt.
- **Doanh thu thuần `(10)`** = `(01) - (02)`.
- **Giá vốn hàng bán `(11)`**: Tổng `(OrderItem.quantity × ProductVariant.costPrice)` của các đơn thuộc tập doanh thu đang tính.
- **Lợi nhuận gộp `(20)`** = `(10) - (11)`.
- **Doanh thu tài chính `(21)`**: Tổng `discount_amount` (chiết khấu thanh toán NCC cho hưởng) từ `supplier_payment_allocations` (`ACTIVE`).
- **Chi phí bán hàng & quản lý `(24)`**: Tổng `amount` của các `payment_vouchers` có `status = 'PAID'` và `is_pnl_counted = true` trong kỳ.
- **Lợi nhuận thuần từ HĐKD `(30)`** = `(20) + (21) - (24)`.

---

## 3. Kế hoạch Phân chia Wave & Giao Task cho Từng Model

| Giai đoạn | Task ID | Model | Nội dung bàn giao & Kiểm chứng |
|---|---|---|---|
| **Stage 2** | `TASK-00` | `inherit` *(Gemini 4 Carbon - High)* | Viết `V56__add_accounting_erp_expansion.sql`, toàn bộ JPA Entities mới (`CashAccount`, `SupplierFinanceProfile`, `SupplierInvoice`, `SupplierInvoiceGrnLink`, `SupplierInvoiceItem`, `PaymentVoucher`, `SupplierPaymentAllocation`, `EInvoiceErrorNotice`, `EInvoiceIntegrationLog`), Enums & ErrorCodes; chạy pass `ThreeLayerArchitectureTest`. |
| **Stage 3 (Parallel BE)** | `TASK-01` | `pro` | BE UC-26 (Cashbook, Payment Vouchers `05-TT`/`02-TT`/`UNC`, Approval >20M, Refund linkage sang UC-11.8/11.9 & UC-25.1) + Unit tests. |
| **Stage 3 (Parallel BE)** | `TASK-02` | `pro` | BE UC-27 (Supplier Finance Profile, Supplier Invoices, 3-Way Matching, FIFO AP Allocation, AP Reconciliation PDF) + Unit tests. |
| **Stage 3 (Parallel BE)** | `TASK-03` | `pro` | BE UC-24 (Revenue, P&L `B02-DNN` + drill-down, AR/AP Debt Aging, Inventory Valuation, Excel POI & OpenPDF Export + AR Reconciliation PDF) + Unit tests. |
| **Stage 3 (Parallel BE)** | `TASK-04` | `pro` | BE UC-28 (`ElectronicInvoiceProviderAdapter`, `04/SS-HĐĐT`, Biên bản thỏa thuận, Điều chỉnh/Thay thế theo NĐ 70/2025, Email HĐĐT) + Unit tests. |
| **Stage 4 (Parallel FE)** | `TASK-05` | `flash` | BE + FE UC-27.1 (`AccountingDashboardController`, `AccountingDashboardPage.tsx`, `AccountingTaskCenterPage.tsx`). |
| **Stage 4 (Parallel FE)** | `TASK-06` | `flash` | FE UC-26 & UC-27 (`PaymentVouchersPage.tsx`, `AccountsPayablePage.tsx`, `OfficialVoucherPrintModal.tsx` đồng bộ `01-TT`/`02-TT`/`05-TT`/`UNC`, nút Biên bản đối chiếu ở `CustomerDebtDetailPage.tsx`). |
| **Stage 4 (Parallel FE)** | `TASK-07` | `flash` | FE UC-24 & nâng cấp UC-28 (`FinancialReportsPage.tsx`, nâng cấp `SalesInvoicesPage.tsx`). |
| **Stage 5 (QA & Gate)** | `TASK-08` | `flash_lite` | Quét kiểm tra Zero-Touch Boundary (0 file của Hiếu/Nam/Lâm/Quang bị chạm), chuẩn mã biểu mẫu pháp lý & tiếng Việt, không CSS rời. |
| **Stage 5 (QA & Gate)** | `TASK-09` | `pro` | Kiểm thử độc lập RBAC, chặn tự duyệt, rule >20tr, chặn chi khi lệch 3 chiều, chặn hủy HĐĐT đã ký số, khép kín hoàn tiền UC-11.8/11.9; build full BE + FE. |
