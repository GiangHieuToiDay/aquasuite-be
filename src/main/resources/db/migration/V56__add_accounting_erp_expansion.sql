-- V56: Accounting & Financial ERP Expansion (UC-24 Accountant, UC-26, UC-27, UC-27.1, UC-28)
-- Zero-touch migration: only creates new extension tables; does NOT alter existing tables owned by other modules.

-- 1. Cash & Bank Accounts (S07-DN / S08-DN)
CREATE TABLE IF NOT EXISTS public.cash_accounts (
    cash_account_id     UUID PRIMARY KEY,
    account_code        VARCHAR(50) NOT NULL UNIQUE,
    account_name        VARCHAR(150) NOT NULL,
    account_type        VARCHAR(20) NOT NULL,
    bank_name           VARCHAR(150),
    bank_branch         VARCHAR(150),
    bank_account_no     VARCHAR(60),
    account_holder      VARCHAR(150),
    opening_balance     NUMERIC(15, 2) NOT NULL DEFAULT 0,
    current_balance     NUMERIC(15, 2) NOT NULL DEFAULT 0,
    min_alert_balance   NUMERIC(15, 2) NOT NULL DEFAULT 5000000,
    is_default          BOOLEAN NOT NULL DEFAULT FALSE,
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    note                TEXT,
    version             INTEGER NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_cash_accounts_type CHECK (account_type IN ('CASH', 'BANK')),
    CONSTRAINT chk_cash_accounts_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX IF NOT EXISTS idx_cash_accounts_type_status
    ON public.cash_accounts (account_type, status);

-- Seed default Cash & Bank accounts safely
INSERT INTO public.cash_accounts (
    cash_account_id, account_code, account_name, account_type,
    bank_name, bank_account_no, account_holder,
    opening_balance, current_balance, min_alert_balance, is_default, status
) VALUES
    ('00000000-0000-0000-0000-000000000111', 'CASH_MAIN', 'Quỹ tiền mặt tại cửa hàng (TK 1111)', 'CASH',
     NULL, NULL, 'Thủ quỹ AquaSuite', 50000000.00, 50000000.00, 10000000.00, TRUE, 'ACTIVE'),
    ('00000000-0000-0000-0000-000000000112', 'BANK_MAIN', 'Tài khoản Ngân hàng Vietcombank (TK 1121)', 'BANK',
     'Vietcombank', '0011009998888', 'CONG TY TNHH AQUASUITE VIET NAM', 200000000.00, 200000000.00, 20000000.00, TRUE, 'ACTIVE')
ON CONFLICT (account_code) DO NOTHING;

-- 2. Supplier Finance Profiles (1-1 extension of public.suppliers without touching suppliers table)
CREATE TABLE IF NOT EXISTS public.supplier_finance_profiles (
    supplier_id                 UUID PRIMARY KEY REFERENCES public.suppliers(supplier_id) ON DELETE CASCADE,
    bank_name                   VARCHAR(150),
    bank_branch                 VARCHAR(150),
    bank_account_no             VARCHAR(60),
    bank_account_holder         VARCHAR(150),
    default_payment_term_days   INTEGER NOT NULL DEFAULT 30,
    credit_limit                NUMERIC(15, 2) NOT NULL DEFAULT 0,
    note                        TEXT,
    updated_by                  UUID REFERENCES public.users(id) ON DELETE SET NULL,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_supplier_finance_term_days CHECK (default_payment_term_days >= 0)
);

-- 3. Supplier Invoices (Accounts Payable & 3-Way Matching Header)
CREATE TABLE IF NOT EXISTS public.supplier_invoices (
    supplier_invoice_id         UUID PRIMARY KEY,
    system_invoice_code         VARCHAR(60) NOT NULL UNIQUE,
    supplier_id                 UUID NOT NULL REFERENCES public.suppliers(supplier_id) ON DELETE RESTRICT,
    purchase_order_id           UUID REFERENCES public.purchase_orders(purchase_order_id) ON DELETE RESTRICT,
    supplier_invoice_no         VARCHAR(100) NOT NULL,
    invoice_symbol              VARCHAR(30),
    invoice_date                DATE NOT NULL,
    due_date                    DATE NOT NULL,
    goods_subtotal              NUMERIC(15, 2) NOT NULL DEFAULT 0,
    discount_amount             NUMERIC(15, 2) NOT NULL DEFAULT 0,
    vat_amount                  NUMERIC(15, 2) NOT NULL DEFAULT 0,
    landed_cost_amount          NUMERIC(15, 2) NOT NULL DEFAULT 0,
    total_amount                NUMERIC(15, 2) NOT NULL DEFAULT 0,
    paid_amount                 NUMERIC(15, 2) NOT NULL DEFAULT 0,
    matching_status             VARCHAR(32) NOT NULL DEFAULT 'PENDING_REVIEW',
    matching_summary            JSONB,
    discrepancy_approved        BOOLEAN NOT NULL DEFAULT FALSE,
    discrepancy_approval_note   TEXT,
    discrepancy_approved_by     UUID REFERENCES public.users(id) ON DELETE SET NULL,
    discrepancy_approved_at     TIMESTAMPTZ,
    payment_status              VARCHAR(32) NOT NULL DEFAULT 'UNPAID',
    status                      VARCHAR(32) NOT NULL DEFAULT 'CONFIRMED',
    attachment_url              TEXT,
    note                        TEXT,
    created_by                  UUID NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
    version                     INTEGER NOT NULL DEFAULT 0,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_supplier_invoices_matching_status
        CHECK (matching_status IN ('PENDING_REVIEW', 'MATCHED', 'PARTIALLY_MATCHED', 'MISMATCHED')),
    CONSTRAINT chk_supplier_invoices_payment_status
        CHECK (payment_status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID')),
    CONSTRAINT chk_supplier_invoices_status
        CHECK (status IN ('DRAFT', 'CONFIRMED', 'VOIDED'))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_supplier_invoices_active_number
    ON public.supplier_invoices (supplier_id, lower(supplier_invoice_no), lower(coalesce(invoice_symbol, '')))
    WHERE status <> 'VOIDED';

CREATE INDEX IF NOT EXISTS idx_supplier_invoices_supplier_id
    ON public.supplier_invoices (supplier_id);
CREATE INDEX IF NOT EXISTS idx_supplier_invoices_po_id
    ON public.supplier_invoices (purchase_order_id);
CREATE INDEX IF NOT EXISTS idx_supplier_invoices_due_payment
    ON public.supplier_invoices (due_date, payment_status, status);
CREATE INDEX IF NOT EXISTS idx_supplier_invoices_matching
    ON public.supplier_invoices (matching_status, status);

-- 4. Supplier Invoice <-> Goods Receipt N-N Link
CREATE TABLE IF NOT EXISTS public.supplier_invoice_grn_links (
    link_id                 UUID PRIMARY KEY,
    supplier_invoice_id     UUID NOT NULL REFERENCES public.supplier_invoices(supplier_invoice_id) ON DELETE CASCADE,
    goods_receipt_id        UUID NOT NULL REFERENCES public.goods_receipts(goods_receipt_id) ON DELETE RESTRICT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_supplier_invoice_grn UNIQUE (supplier_invoice_id, goods_receipt_id)
);

CREATE INDEX IF NOT EXISTS idx_supplier_invoice_grn_invoice
    ON public.supplier_invoice_grn_links (supplier_invoice_id);
CREATE INDEX IF NOT EXISTS idx_supplier_invoice_grn_receipt
    ON public.supplier_invoice_grn_links (goods_receipt_id);

-- 5. Supplier Invoice Line Items (3-Way Matching Line Details & Landed Cost Allocation)
CREATE TABLE IF NOT EXISTS public.supplier_invoice_items (
    supplier_invoice_item_id    UUID PRIMARY KEY,
    supplier_invoice_id         UUID NOT NULL REFERENCES public.supplier_invoices(supplier_invoice_id) ON DELETE CASCADE,
    purchase_order_item_id      UUID REFERENCES public.purchase_order_items(purchase_order_item_id) ON DELETE RESTRICT,
    variant_id                  UUID NOT NULL REFERENCES public.product_variants(variant_id) ON DELETE RESTRICT,
    sku                         VARCHAR(100),
    item_name                   VARCHAR(255) NOT NULL,
    unit                        VARCHAR(50) NOT NULL,
    po_qty_snapshot             NUMERIC(12, 2) NOT NULL DEFAULT 0,
    grn_qty_snapshot            NUMERIC(12, 2) NOT NULL DEFAULT 0,
    invoiced_qty                NUMERIC(12, 2) NOT NULL,
    po_unit_cost_snapshot       NUMERIC(15, 2) NOT NULL DEFAULT 0,
    invoiced_unit_cost          NUMERIC(15, 2) NOT NULL,
    discount_amount             NUMERIC(15, 2) NOT NULL DEFAULT 0,
    vat_rate                    NUMERIC(5, 2) NOT NULL DEFAULT 0,
    vat_amount                  NUMERIC(15, 2) NOT NULL DEFAULT 0,
    allocated_landed_cost       NUMERIC(15, 2) NOT NULL DEFAULT 0,
    line_total                  NUMERIC(15, 2) NOT NULL,
    line_match_status           VARCHAR(32) NOT NULL DEFAULT 'MATCHED',
    match_note                  TEXT,
    CONSTRAINT chk_supplier_invoice_items_match
        CHECK (line_match_status IN ('MATCHED', 'QTY_MISMATCH', 'PRICE_MISMATCH'))
);

CREATE INDEX IF NOT EXISTS idx_supplier_invoice_items_invoice
    ON public.supplier_invoice_items (supplier_invoice_id);
CREATE INDEX IF NOT EXISTS idx_supplier_invoice_items_variant
    ON public.supplier_invoice_items (variant_id);

-- 6. Payment Vouchers & Disbursements (UC-26: Mẫu 05-TT, Mẫu 02-TT, Ủy nhiệm chi)
CREATE TABLE IF NOT EXISTS public.payment_vouchers (
    voucher_id                      UUID PRIMARY KEY,
    idempotency_key                 UUID UNIQUE,
    voucher_code                    VARCHAR(60) NOT NULL UNIQUE,
    voucher_book                    VARCHAR(30) NOT NULL DEFAULT 'SQ-2026',
    voucher_category                VARCHAR(40) NOT NULL,
    payee_type                      VARCHAR(20) NOT NULL,
    supplier_id                     UUID REFERENCES public.suppliers(supplier_id) ON DELETE RESTRICT,
    customer_id                     UUID REFERENCES public.customers(customer_id) ON DELETE RESTRICT,
    order_id                        UUID REFERENCES public.orders(order_id) ON DELETE RESTRICT,
    linked_refund_transaction_id    UUID REFERENCES public.transactions(transaction_id) ON DELETE RESTRICT,
    cash_account_id                 UUID NOT NULL REFERENCES public.cash_accounts(cash_account_id) ON DELETE RESTRICT,
    target_cash_account_id          UUID REFERENCES public.cash_accounts(cash_account_id) ON DELETE RESTRICT,
    payment_method                  VARCHAR(30) NOT NULL,
    debit_account                   VARCHAR(20) NOT NULL,
    credit_account                  VARCHAR(20) NOT NULL,
    is_pnl_counted                  BOOLEAN NOT NULL DEFAULT FALSE,
    voucher_date                    DATE NOT NULL DEFAULT CURRENT_DATE,
    amount                          NUMERIC(15, 2) NOT NULL,
    payment_discount_amount         NUMERIC(15, 2) NOT NULL DEFAULT 0,
    recipient_name                  VARCHAR(200) NOT NULL,
    recipient_address               TEXT,
    recipient_bank_name             VARCHAR(150),
    recipient_bank_account          VARCHAR(60),
    reason                          TEXT NOT NULL,
    attached_doc_count              INTEGER NOT NULL DEFAULT 0,
    attached_doc_refs               TEXT,
    bank_reference_no               VARCHAR(100),
    status                          VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    requires_owner_approval         BOOLEAN NOT NULL DEFAULT FALSE,
    rejection_reason                TEXT,
    void_reason                     TEXT,
    created_by                      UUID NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
    submitted_at                    TIMESTAMPTZ,
    approved_by                     UUID REFERENCES public.users(id) ON DELETE RESTRICT,
    approved_at                     TIMESTAMPTZ,
    rejected_by                     UUID REFERENCES public.users(id) ON DELETE RESTRICT,
    rejected_at                     TIMESTAMPTZ,
    paid_by                         UUID REFERENCES public.users(id) ON DELETE RESTRICT,
    paid_at                         TIMESTAMPTZ,
    voided_by                       UUID REFERENCES public.users(id) ON DELETE RESTRICT,
    voided_at                       TIMESTAMPTZ,
    version                         INTEGER NOT NULL DEFAULT 0,
    created_at                      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_payment_vouchers_amount CHECK (amount > 0),
    CONSTRAINT chk_payment_vouchers_category CHECK (voucher_category IN (
        'SUPPLIER_PAYMENT', 'CUSTOMER_REFUND', 'OPERATING_EXPENSE',
        'FREIGHT_LANDED_COST', 'PETTY_CASH', 'INTERNAL_TRANSFER'
    )),
    CONSTRAINT chk_payment_vouchers_payee CHECK (payee_type IN ('SUPPLIER', 'CUSTOMER', 'STAFF', 'OTHER')),
    CONSTRAINT chk_payment_vouchers_method CHECK (payment_method IN ('CASH', 'BANK_TRANSFER')),
    CONSTRAINT chk_payment_vouchers_status CHECK (status IN (
        'DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'PAID', 'REJECTED', 'CANCELLED', 'VOIDED'
    ))
);

CREATE INDEX IF NOT EXISTS idx_payment_vouchers_status_date
    ON public.payment_vouchers (status, voucher_date DESC);
CREATE INDEX IF NOT EXISTS idx_payment_vouchers_category_pnl
    ON public.payment_vouchers (voucher_category, is_pnl_counted, status);
CREATE INDEX IF NOT EXISTS idx_payment_vouchers_cash_account
    ON public.payment_vouchers (cash_account_id, status);
CREATE INDEX IF NOT EXISTS idx_payment_vouchers_supplier
    ON public.payment_vouchers (supplier_id);
CREATE INDEX IF NOT EXISTS idx_payment_vouchers_refund_tx
    ON public.payment_vouchers (linked_refund_transaction_id);

-- 7. Supplier Payment Allocations (FIFO / Specific AP Invoice Settlement)
CREATE TABLE IF NOT EXISTS public.supplier_payment_allocations (
    allocation_id           UUID PRIMARY KEY,
    voucher_id              UUID NOT NULL REFERENCES public.payment_vouchers(voucher_id) ON DELETE CASCADE,
    supplier_invoice_id     UUID NOT NULL REFERENCES public.supplier_invoices(supplier_invoice_id) ON DELETE RESTRICT,
    allocated_amount        NUMERIC(15, 2) NOT NULL,
    discount_amount         NUMERIC(15, 2) NOT NULL DEFAULT 0,
    status                  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reversed_at             TIMESTAMPTZ,
    CONSTRAINT chk_supplier_payment_allocations_status CHECK (status IN ('ACTIVE', 'REVERSED')),
    CONSTRAINT uq_supplier_payment_voucher_invoice UNIQUE (voucher_id, supplier_invoice_id)
);

CREATE INDEX IF NOT EXISTS idx_supplier_payment_alloc_voucher
    ON public.supplier_payment_allocations (voucher_id, status);
CREATE INDEX IF NOT EXISTS idx_supplier_payment_alloc_invoice
    ON public.supplier_payment_allocations (supplier_invoice_id, status);

-- 8. E-Invoice Error Notices & Agreements (UC-28: Mẫu 04/SS-HĐĐT, Biên bản thỏa thuận, Điều chỉnh/Thay thế per NĐ 70/2025/NĐ-CP)
CREATE TABLE IF NOT EXISTS public.einvoice_error_notices (
    notice_id                   UUID PRIMARY KEY,
    notice_code                 VARCHAR(60) NOT NULL UNIQUE,
    original_invoice_id         UUID NOT NULL REFERENCES public.sales_invoices(invoice_id) ON DELETE RESTRICT,
    resulting_invoice_id        UUID REFERENCES public.sales_invoices(invoice_id) ON DELETE RESTRICT,
    modification_request_id     UUID REFERENCES public.order_modification_requests(modification_request_id) ON DELETE SET NULL,
    action_type                 VARCHAR(30) NOT NULL,
    error_category              VARCHAR(40) NOT NULL,
    agreement_doc_no            VARCHAR(100),
    agreement_date              DATE,
    agreement_file_url          TEXT,
    legal_reference_text        TEXT NOT NULL,
    error_reason                TEXT NOT NULL,
    tax_authority_status        VARCHAR(30) NOT NULL DEFAULT 'SUBMITTED',
    provider_reference_id       VARCHAR(100),
    created_by                  UUID NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_einvoice_notices_action CHECK (action_type IN ('NOTICE_04_SS', 'ADJUSTMENT', 'REPLACEMENT')),
    CONSTRAINT chk_einvoice_notices_category CHECK (error_category IN ('BUYER_NAME_ADDRESS', 'TAX_CODE_AMOUNT_ITEMS')),
    CONSTRAINT chk_einvoice_notices_tax_status CHECK (tax_authority_status IN ('DRAFT', 'SUBMITTED', 'ACCEPTED', 'REJECTED'))
);

CREATE INDEX IF NOT EXISTS idx_einvoice_error_notices_original
    ON public.einvoice_error_notices (original_invoice_id);
CREATE INDEX IF NOT EXISTS idx_einvoice_error_notices_mod_req
    ON public.einvoice_error_notices (modification_request_id);

-- 9. E-Invoice Integration Audit Logs (Provider Adapter Calls & Email Dispatches)
CREATE TABLE IF NOT EXISTS public.einvoice_integration_logs (
    log_id                  UUID PRIMARY KEY,
    invoice_id              UUID NOT NULL REFERENCES public.sales_invoices(invoice_id) ON DELETE CASCADE,
    idempotency_key         UUID,
    provider_code           VARCHAR(50) NOT NULL,
    action_name             VARCHAR(50) NOT NULL,
    request_summary         JSONB,
    response_summary        JSONB,
    status                  VARCHAR(30) NOT NULL,
    error_message           TEXT,
    actor_id                UUID REFERENCES public.users(id) ON DELETE SET NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_einvoice_integration_logs_invoice
    ON public.einvoice_integration_logs (invoice_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_einvoice_integration_logs_idempotency
    ON public.einvoice_integration_logs (idempotency_key)
    WHERE idempotency_key IS NOT NULL;
