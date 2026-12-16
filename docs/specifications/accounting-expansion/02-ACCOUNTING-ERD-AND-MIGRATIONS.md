# 02 — Accounting ERD & Flyway Migration Plan (`V56+`)

## 1. Nguyên tắc Thiết kế Schema & ArchUnit Compliance

1. **Không sửa bảng hiện có của thành viên khác**: Toàn bộ dữ liệu mở rộng đặt trong các bảng mới thuộc migration **`V56__add_accounting_erp_expansion.sql`**.
2. **Tuân thủ Rule 7 `ThreeLayerArchitectureTest`**:
   - Các JPA `@Entity` mới đặt tại `com.aquasuite.ims.entity.finance` (và `entity.sales` cho bảng thông báo/lịch sử HĐĐT gắn trực tiếp với `sales_invoices`).
   - **Tuyệt đối không dùng `@ManyToOne` / `@OneToMany` chéo domain**: Mọi liên kết từ `entity.finance.*` sang `suppliers`, `purchase_orders`, `goods_receipts`, `orders`, `customers`, `sales_invoices`, `users` chỉ khai báo bằng trường scalar `UUID` trong Java, trong khi ở mức PostgreSQL vẫn khai báo đầy đủ `FOREIGN KEY` để bảo đảm toàn vẹn dữ liệu vật lý.
3. **Chuẩn số học tiền tệ & kiểm soát đồng thời**:
   - Mọi cột tiền dùng `NUMERIC(15, 2) NOT NULL DEFAULT 0`.
   - Mọi chứng từ có vòng đời phê duyệt/thanh toán dùng cột `version INT NOT NULL DEFAULT 0` (`@Version`) kết hợp `PESSIMISTIC_WRITE` khi chi tiền / phân bổ công nợ và `idempotency_key UUID` chống gửi trùng.

---

## 2. Sơ đồ Quan hệ Thực thể Mở rộng (ERD)

```mermaid
erDiagram
    CASH_ACCOUNTS ||--o{ PAYMENT_VOUCHERS : "funds / transfers"
    SUPPLIERS ||--o| SUPPLIER_FINANCE_PROFILES : "extended by (scalar UUID)"
    SUPPLIERS ||--o{ SUPPLIER_INVOICES : "bills (scalar UUID)"
    PURCHASE_ORDERS ||--o{ SUPPLIER_INVOICES : "matched against (scalar UUID)"
    SUPPLIER_INVOICES ||--|{ SUPPLIER_INVOICE_ITEMS : "contains"
    SUPPLIER_INVOICES ||--o{ SUPPLIER_INVOICE_GRN_LINKS : "links GRNs"
    GOODS_RECEIPTS ||--o{ SUPPLIER_INVOICE_GRN_LINKS : "referenced by (scalar UUID)"
    PAYMENT_VOUCHERS ||--o{ SUPPLIER_PAYMENT_ALLOCATIONS : "settles"
    SUPPLIER_INVOICES ||--o{ SUPPLIER_PAYMENT_ALLOCATIONS : "allocated to"
    TRANSACTIONS ||--o| PAYMENT_VOUCHERS : "refund linked (optional)"
    SALES_INVOICES ||--o{ EINVOICE_INTEGRATION_LOGS : "audits"
    SALES_INVOICES ||--o{ EINVOICE_ERROR_NOTICES : "04/SS-HDDT & agreements"

    CASH_ACCOUNTS {
        uuid cash_account_id PK
        varchar account_code UK
        varchar account_name
        varchar account_type "CASH | BANK"
        varchar bank_name
        varchar bank_account_no
        varchar account_holder
        numeric opening_balance
        numeric current_balance
        numeric min_alert_balance
        boolean is_default
        varchar status "ACTIVE | INACTIVE"
        int version
    }

    SUPPLIER_FINANCE_PROFILES {
        uuid supplier_id PK_FK
        varchar bank_name
        varchar bank_account_no
        varchar bank_account_holder
        int default_payment_term_days
        numeric credit_limit
        text note
    }

    SUPPLIER_INVOICES {
        uuid supplier_invoice_id PK
        varchar system_invoice_code UK "SINV-YYYYMM-XXXX"
        uuid supplier_id FK
        uuid purchase_order_id FK
        varchar supplier_invoice_no
        varchar invoice_symbol
        date invoice_date
        date due_date
        numeric goods_subtotal
        numeric discount_amount
        numeric vat_amount
        numeric landed_cost_amount
        numeric total_amount
        numeric paid_amount
        varchar matching_status "PENDING_REVIEW | MATCHED | PARTIALLY_MATCHED | MISMATCHED"
        jsonb matching_summary
        varchar payment_status "UNPAID | PARTIALLY_PAID | PAID"
        varchar status "DRAFT | CONFIRMED | VOIDED"
        int version
    }

    SUPPLIER_INVOICE_ITEMS {
        uuid supplier_invoice_item_id PK
        uuid supplier_invoice_id FK
        uuid purchase_order_item_id FK
        uuid variant_id FK
        varchar sku
        varchar item_name
        varchar unit
        numeric po_qty_snapshot
        numeric grn_qty_snapshot
        numeric invoiced_qty
        numeric po_unit_cost_snapshot
        numeric invoiced_unit_cost
        numeric vat_rate
        numeric allocated_landed_cost
        numeric line_total
        varchar line_match_status "MATCHED | QTY_MISMATCH | PRICE_MISMATCH"
    }

    PAYMENT_VOUCHERS {
        uuid voucher_id PK
        uuid idempotency_key UK
        varchar voucher_code UK "PC-YYYYMM-XXXX | DNTT-YYYYMM-XXXX"
        varchar voucher_book
        varchar voucher_category "SUPPLIER_PAYMENT | CUSTOMER_REFUND | OPERATING_EXPENSE | FREIGHT_LANDED_COST | PETTY_CASH | INTERNAL_TRANSFER"
        varchar payee_type "SUPPLIER | CUSTOMER | STAFF | OTHER"
        uuid supplier_id FK
        uuid customer_id FK
        uuid order_id FK
        uuid linked_refund_transaction_id FK
        uuid cash_account_id FK
        uuid target_cash_account_id FK
        varchar payment_method "CASH | BANK_TRANSFER"
        varchar debit_account "331 | 131 | 641 | 642 | 111 | 112"
        varchar credit_account "111 | 112"
        boolean is_pnl_counted
        numeric amount
        numeric payment_discount_amount
        varchar recipient_name
        varchar recipient_address
        varchar recipient_bank_name
        varchar recipient_bank_account
        text reason
        int attached_doc_count
        varchar bank_reference_no
        varchar status "DRAFT | PENDING_APPROVAL | APPROVED | PAID | REJECTED | CANCELLED | VOIDED"
        boolean requires_owner_approval
        uuid created_by
        uuid approved_by
        timestamptz approved_at
        uuid paid_by
        timestamptz paid_at
        int version
    }

    SUPPLIER_PAYMENT_ALLOCATIONS {
        uuid allocation_id PK
        uuid voucher_id FK
        uuid supplier_invoice_id FK
        numeric allocated_amount
        numeric discount_amount
        varchar status "ACTIVE | REVERSED"
    }

    EINVOICE_ERROR_NOTICES {
        uuid notice_id PK
        varchar notice_code UK "TB04-YYYYMM-XXXX"
        uuid original_invoice_id FK
        uuid resulting_invoice_id FK
        uuid modification_request_id FK
        varchar action_type "NOTICE_04_SS | ADJUSTMENT | REPLACEMENT"
        varchar error_category "BUYER_NAME_ADDRESS | TAX_CODE_AMOUNT_ITEMS"
        varchar agreement_doc_no
        date agreement_date
        text agreement_file_url
        text error_reason
        varchar tax_authority_status "DRAFT | SUBMITTED | ACCEPTED | REJECTED"
        uuid created_by
        timestamptz created_at
    }
```

---

## 3. Danh mục Bảng trong `V56__add_accounting_erp_expansion.sql`

| STT | Tên bảng mới | Domain Entity | Mục đích & Ràng buộc chính |
|---|---|---|---|
| 1 | `cash_accounts` | `entity.finance.CashAccount` | Quản lý Quỹ tiền mặt (`CASH` - Sổ `S07-DN`) và Tài khoản ngân hàng (`BANK` - Sổ `S08-DN`). Seed mặc định 1 Quỹ tiền mặt chính (`CASH_MAIN`) và 1 TK Ngân hàng chính (`BANK_MAIN`). |
| 2 | `supplier_finance_profiles` | `entity.finance.SupplierFinanceProfile` | Bảng mở rộng 1-1 (`supplier_id` PK) lưu STK ngân hàng, tên ngân hàng, chủ TK, kỳ hạn nợ mặc định (`default_payment_term_days`, mặc định 30 ngày) — **không sửa bảng `suppliers`**. |
| 3 | `supplier_invoices` | `entity.finance.SupplierInvoice` | Hóa đơn đầu vào NCC, lưu kết quả đối chiếu 3 chiều (`matching_status`, `matching_summary`), chi phí mua hàng (`landed_cost_amount`), hạn thanh toán (`due_date`). Unique `(supplier_id, lower(supplier_invoice_no), lower(coalesce(invoice_symbol, '')))` khi `status <> 'VOIDED'` để **chặn trùng hóa đơn NCC**. |
| 4 | `supplier_invoice_grn_links` | `entity.finance.SupplierInvoiceGrnLink` | Bảng nối N-N cho phép 1 Hóa đơn NCC đối chiếu với 1 hoặc nhiều Phiếu nhập kho (`goods_receipt_id`) của cùng PO. |
| 5 | `supplier_invoice_items` | `entity.finance.SupplierInvoiceItem` | Chi tiết từng dòng SKU trên hóa đơn đầu vào kèm snapshot SL/giá đặt (`PO`), SL đã nhập (`GRN`), SL/giá hóa đơn và chi phí vận chuyển phân bổ (`allocated_landed_cost`). |
| 6 | `payment_vouchers` | `entity.finance.PaymentVoucher` | Chứng từ Đề nghị chi (`05-TT`) & Phiếu chi (`02-TT` / `UNC`). Có cờ `is_pnl_counted` (chuẩn KiotViet), `debit_account`/`credit_account` (chuẩn TT 99/2025 & TT 133/2016), `requires_owner_approval` (`amount > 20000000`), `linked_refund_transaction_id` nối với hoàn tiền khách hàng. |
| 7 | `supplier_payment_allocations` | `entity.finance.SupplierPaymentAllocation` | Phân bổ tiền chi trả nợ NCC (FIFO hoặc đích danh) và chiết khấu thanh toán (`discount_amount`) vào từng `supplier_invoices`. |
| 8 | `einvoice_error_notices` | `entity.sales.EInvoiceErrorNotice` | Lưu Thông báo sai sót `Mẫu 04/SS-HĐĐT` và Biên bản thỏa thuận điều chỉnh/thay thế HĐĐT theo NĐ 70/2025/NĐ-CP & TT 32/2025/TT-BTC. |
| 9 | `einvoice_integration_logs` | `entity.sales.EInvoiceIntegrationLog` | Nhật ký gọi Adapter HĐĐT (provider, action, idempotency_key, sanitized request/response summary, status, error_message) phục vụ đối soát & retry an toàn. |

---

## 4. Chiến lược An toàn Dữ liệu & Tương thích Ngược

- **Zero Breaking Changes**: Không có lệnh `DROP`, `ALTER COLUMN` hay `RENAME` nào trên bất kỳ bảng `V1`–`V55` nào.
- **Đối chiếu Số dư Sổ quỹ Lịch sử**:
  - Tổng thu trên Sổ quỹ kết hợp cả dòng thu đơn hàng/COD đã `VERIFIED` trong `transactions` và các bút toán chuyển quỹ trong `payment_vouchers` (`PAID`), bảo đảm số liệu khớp xuyên suốt với các đơn hàng đã chạy trước `V56`.
- **Rollback Strategy**: Toàn bộ bảng mới độc lập, nếu cần hoàn tác trong môi trường dev chỉ liên quan đến nhóm bảng mới của `V56` mà không làm hỏng dữ liệu các module khác.
