-- PR 3: Yêu cầu báo giá (RFQ) + chọn hàng loạt từ Tồn kho

CREATE TABLE public.quotation_requests (
    rfq_id       UUID PRIMARY KEY,
    rfq_code     VARCHAR(100) NOT NULL UNIQUE,
    supplier_id  UUID NOT NULL REFERENCES public.suppliers(supplier_id) ON DELETE RESTRICT,
    status       VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    message_text TEXT NOT NULL,
    note         TEXT,
    sent_at      TIMESTAMPTZ,
    created_by   UUID NOT NULL,
    version      INT NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_rfq_status CHECK (status IN ('DRAFT', 'SENT', 'QUOTED', 'CLOSED', 'CANCELLED'))
);

CREATE INDEX idx_rfq_supplier_status ON public.quotation_requests (supplier_id, status);
CREATE INDEX idx_rfq_created_at ON public.quotation_requests (created_at DESC);

CREATE TABLE public.quotation_request_items (
    rfq_item_id  UUID PRIMARY KEY,
    rfq_id       UUID NOT NULL REFERENCES public.quotation_requests(rfq_id) ON DELETE CASCADE,
    variant_id   UUID NOT NULL REFERENCES public.product_variants(variant_id) ON DELETE RESTRICT,
    sku          VARCHAR(100) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    unit         VARCHAR(50) NOT NULL,
    quantity     NUMERIC(12,2) NOT NULL,
    note         TEXT,
    sort_order   INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_rfqi_rfq_variant UNIQUE (rfq_id, variant_id),
    CONSTRAINT chk_rfqi_qty CHECK (quantity > 0)
);

CREATE INDEX idx_rfqi_variant_id ON public.quotation_request_items (variant_id);
