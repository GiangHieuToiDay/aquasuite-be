# 01 — Codebase Audit, Zero-Touch Boundary & UC Synchronization Plan

- **Work Scope**: Accounting & Financial ERP Expansion (`UC-26`, `UC-27`, `UC-27.1`, `UC-24 Accountant`, `UC-28`)
- **Owner**: Nguyễn Quang Hào
- **Baseline**: `aquasuite-be` (Spring Boot 3.5.16, Java 21, Flyway `V1`–`V55`) & `aquasuite-fe` (React 19, Vite 8, RTK Query, Tailwind CSS 4)

---

## 1. Hiện trạng Mã nguồn Liên quan đã Khảo sát

### 1.1. Các thành phần tài chính – kế toán đã vận hành
- **`transactions` (`entity.finance.Transaction`)**: Đang lưu cả phiếu thu đơn hàng (`RECEIPT`), thu hộ COD (`COD`), và bút toán chờ hoàn tiền khách hàng (`EXPENSE` / `payment_type = REFUND` / `category = CUSTOMER_REFUND` / `status = PENDING`).
- **`payment_invoice_allocations` & `payment_receipt_refund_settlements`**: Phục vụ phân bổ tiền thu vào hóa đơn điện tử (UC-25.1) và khấu trừ số dư khả dụng của phiếu thu gốc khi hoàn tiền.
- **`sales_invoices` & `sales_invoice_items` (`entity.sales.*`)**: Quản lý vòng đời hóa đơn nội bộ (`DRAFT -> ISSUED / DISPATCHED / CANCELLED`), đã có `GET /api/v1/sales/invoices`, `GET /api/v1/sales/invoices/stats` và `POST /api/v1/sales/invoices/{invoiceId}/electronic-integration` cùng màn hình `SalesInvoicesPage.tsx` (`/app/invoices`).
- **`CustomerDebtController` & `StatementPdfService`**: Quản lý công nợ phải thu khách hàng (`UC-13.5 – UC-13.8`), xuất sao kê PDF qua thư viện OpenPDF.
- **Hạ tầng xuất Excel (`com.aquasuite.ims.excel.*`)**: Đã có Apache POI 5.3.0 trong `pom.xml`.

### 1.2. Khoảng trống nghiệp vụ (Gap Analysis)
1. **UC-26 (Phiếu chi & Hoàn tiền)**:
   - Chưa có bảng quản lý Sổ quỹ/Tài khoản tiền (`cash_accounts`), Đề nghị thanh toán (`Mẫu 05-TT`) và Phiếu chi (`Mẫu 02-TT` / `Ủy nhiệm chi`).
   - Luồng đổi/hủy đơn (`OrderModificationRequestServiceImpl.java:689`) và từ chối đơn Online đã trả PayOS (`SalesOrderServiceImpl.java:1309`) đang tạo `Transaction` hoàn tiền ở trạng thái `PENDING` nhưng **chưa có API hay màn hình duyệt & xác nhận thực chi** để chuyển sang `VERIFIED` và ghi `PaymentReceiptRefundSettlement`.
2. **UC-27 (Công nợ phải trả NCC & Đối chiếu 3 chiều)**:
   - Bảng `suppliers` hiện chỉ có thông tin liên hệ cơ bản, chưa có STK ngân hàng và kỳ hạn nợ mặc định.
   - Chưa có bảng `supplier_invoices` độc lập với `goods_receipts`, chưa có thuật toán đối chiếu 3 chiều (`PO ↔ GRN ↔ Supplier Invoice`), chưa quản lý tuổi nợ phải trả (AP) hay phân bổ trả nợ NCC theo FIFO/đích danh.
3. **UC-27.1 (Accounting Dashboard & Task Center)**:
   - `DashboardController` hiện tại chỉ phục vụ `SHOP_OWNER`. Chưa có Dashboard Kế toán và Trung tâm công việc Kế toán (gom cảnh báo phiếu chi chờ duyệt, lệch 3 chiều, hoàn tiền chờ chi, nợ NCC đến/quá hạn, HĐĐT sai sót).
4. **UC-24 (Financial Reports cho Accountant)**:
   - Chưa có báo cáo Doanh thu đa chiều cho Kế toán, Báo cáo Lãi/Lỗ chuẩn `B02-DN`/`B02-DNN` có drill-down chứng từ gốc, Báo cáo Tuổi nợ AR/AP (`1–30`, `31–60`, `61–90`, `>90` ngày), Báo cáo Định giá tồn kho và xuất `.xlsx`/`.pdf`.
5. **UC-28 (Tích hợp HĐĐT & Xử lý sai sót theo NĐ 70/2025/NĐ-CP)**:
   - Mới có gắn tay mã HĐĐT. Chưa có tầng `ElectronicInvoiceProviderAdapter` đa nhà cung cấp, chưa có luồng xử lý sai sót chuẩn NĐ 70/2025/NĐ-CP & TT 32/2025/TT-BTC (bỏ hủy HĐĐT đã ký số; tách luồng Thông báo `04/SS-HĐĐT` và luồng Biên bản thỏa thuận + Hóa đơn Điều chỉnh/Thay thế).

---

## 2. Ma trận Bảo vệ Tuyệt đối UC của Thành viên Khác (Zero-Touch Boundary)

Mọi Agent tham gia triển khai **TUYỆT ĐỐI KHÔNG** sửa đổi bất kỳ dòng code, entity, controller, service, cột DB hoặc trang FE nào thuộc sở hữu của các thành viên khác:

| Thành viên | Phạm vi sở hữu được bảo vệ 100% (CẤM SỬA) | Cơ chế kết nối an toàn từ phân hệ Kế toán |
|---|---|---|
| **Giang Trung Hiếu** | `entity/inventory/Supplier.java`, `SupplierProduct.java`, `*/purchasing/PurchaseOrder*`, `*/sales/Quotation*`, `PurchaseOrdersPage*`, `QuotationsPage*` | Tạo bảng phụ `supplier_finance_profiles` (`supplier_id` scalar) bên `finance`; chỉ truy vấn **READ-ONLY** `PurchaseOrderRepository` / `SupplierRepository`. |
| **Phạm Văn Nam** | `*/inventory/GoodsReceipt*`, `*/inventory/Inventory*`, `*/inventory/StockCount*`, `OrderPaymentServiceImpl.java`, `PaymentVerificationServiceImpl.java`, `InventoryPage.tsx`, `PaymentVerificationsPage.tsx` | Không sửa bảng `transactions` hay `goods_receipts`; tạo bảng riêng `payment_vouchers` và `supplier_invoices`; chỉ truy vấn **READ-ONLY** `GoodsReceipt` & `Inventory`. |
| **Nguyễn Bá Lâm** | `SalesOrderServiceImpl.java`, `CartCheckout*`, `OrdersPage.tsx`, `POSOrderCreatePage.tsx`, `OrderDetailPage.tsx` | Đọc trực tiếp bản ghi `transactions` (`EXPENSE` / `CUSTOMER_REFUND` / `PENDING`) do `SalesOrderServiceImpl` đã tạo sẵn để đưa vào hàng đợi hoàn tiền UC-26. |
| **Nguyễn Bá Quang** | `*/fulfillment/Delivery*`, `*/finance/Cod*`, `*/sales/OrderReservation*`, `*/catalog/Bundle*`, `DeliveriesPage.tsx`, `CodCollectionsPage.tsx`, `DepositsPage.tsx`, `CombosPage.tsx` | Chỉ truy vấn **READ-ONLY** dữ liệu giao hàng & COD đã `VERIFIED` để tổng hợp Sổ quỹ và Báo cáo. |
| **Dashboard chung** | `DashboardController.java`, `DashboardService*`, `DashboardPage.tsx` | Tạo controller & trang riêng biệt: `AccountingDashboardController` (`/api/v1/finance/dashboard/*`) & `AccountingDashboardPage.tsx`. |

---

## 3. Kế hoạch Đồng bộ trên Các UC của Nguyễn Quang Hào

Chỉ thực hiện cập nhật đồng bộ (additive, giữ nguyên tương thích ngược) trên 4 cụm UC thuộc sở hữu của Nguyễn Quang Hào:

1. **`UC-11.6 – UC-11.9` (`OrderModificationRequestServiceImpl.java`, `OrderModificationRequestsPage.tsx`)**:
   - Cho phép xem trạng thái Phiếu chi hoàn tiền liên kết từ `refundTransactionId` và điều hướng nhanh sang màn hình `Phiếu chi & Hoàn tiền` (`/app/payment-vouchers`).
   - Khi Phiếu chi hoàn tiền ở UC-26 chuyển sang `PAID`, `PaymentSettlementServiceImpl` cập nhật `transactions.status = 'VERIFIED'` và ghi `PaymentReceiptRefundSettlement`, giúp `refundIsStillPending(...)` tự động mở khóa bước ghi nhận `tax-result`.
   - Hiển thị thông tin/mã tham chiếu *Biên bản thỏa thuận sai sót HĐĐT* (nếu có) trên chi tiết yêu cầu đổi/hủy đơn đã xuất HĐĐT.
2. **`UC-25.1` (`PaymentSettlementServiceImpl.java`, `PaymentAllocationsPage.tsx`)**:
   - Bổ sung phương thức xác nhận hoàn tiền thực tế trong `PaymentSettlementServiceImpl` để ghi `PaymentReceiptRefundSettlement` theo FIFO vào các phiếu thu `VERIFIED` của đơn gốc.
   - Tái sử dụng component biểu mẫu chứng từ chuẩn (`OfficialVoucherPrintModal.tsx`) hỗ trợ hiển thị tiêu đề thông tư (`Thông tư 99/2025/TT-BTC` hoặc `Thông tư 133/2016/TT-BTC`) đồng bộ giữa `Mẫu 01-TT` (Phiếu thu) và `Mẫu 02-TT` (Phiếu chi).
3. **`UC-13.5 – UC-13.8` (`CustomerDebtController.java`, `StatementPdfService.java`, `CustomerDebtDetailPage.tsx`)**:
   - Bổ sung endpoint `GET /api/v1/finance/customer-debts/{customerId}/reconciliation-minutes.pdf` và nút tải **Biên bản đối chiếu & xác nhận công nợ khách hàng** (có bảng tổng hợp số dư đầu kỳ, phát sinh, đã thanh toán, số dư cuối kỳ và khung chữ ký đại diện hai bên).
4. **`UC-28` (`SalesInvoiceController.java`, `SalesInvoiceServiceImpl.java`, `SalesInvoicesPage.tsx`)**:
   - Giữ nguyên chữ ký và hành vi của toàn bộ 8 endpoint hiện có trên `SalesInvoiceController`.
   - Bổ sung các endpoint mới phục vụ phát hành qua `ElectronicInvoiceProviderAdapter`, gửi email HĐĐT, lập thông báo sai sót `04/SS-HĐĐT`, lưu Biên bản thỏa thuận và lập Hóa đơn Điều chỉnh / Thay thế theo NĐ 70/2025/NĐ-CP & TT 32/2025/TT-BTC.
