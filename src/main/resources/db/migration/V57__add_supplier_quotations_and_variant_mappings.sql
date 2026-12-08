-- PR 4: Báo giá NCC (supplier_quotations), File đính kèm MinIO & Gợi ý Mapping SKU NCC

CREATE TABLE public.supplier_variant_mappings (
    mapping_id         UUID PRIMARY KEY,
    supplier_id        UUID NOT NULL REFERENCES public.suppliers(supplier_id) ON DELETE RESTRICT,
    variant_id         UUID NOT NULL REFERENCES public.product_variants(variant_id) ON DELETE RESTRICT,
    supplier_item_code VARCHAR(100) NOT NULL,
    supplier_item_name VARCHAR(255),
    supplier_uom       VARCHAR(50),
    conversion_factor  NUMERIC(12,4) NOT NULL DEFAULT 1.0000,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_svm_conversion CHECK (conversion_factor > 0)
);

CREATE UNIQUE INDEX uq_svm_supplier_item_code
    ON public.supplier_variant_mappings (supplier_id, LOWER(TRIM(supplier_item_code)));
CREATE INDEX idx_svm_supplier_variant ON public.supplier_variant_mappings (supplier_id, variant_id);

CREATE TABLE public.supplier_quotations (
    supplier_quotation_id UUID PRIMARY KEY,
    quotation_code        VARCHAR(100) NOT NULL UNIQUE,
    supplier_id           UUID NOT NULL REFERENCES public.suppliers(supplier_id) ON DELETE RESTRICT,
    rfq_id                UUID REFERENCES public.quotation_requests(rfq_id) ON DELETE RESTRICT,
    supplier_quote_no     VARCHAR(100),
    status                VARCHAR(32) NOT NULL DEFAULT 'DRAFT',

    quotation_date        DATE NOT NULL,
    valid_until           DATE,
    currency              VARCHAR(10) NOT NULL DEFAULT 'VND',
    price_includes_vat    BOOLEAN NOT NULL DEFAULT FALSE,
    vat_rate              NUMERIC(5,2),

    payment_terms         TEXT,
    lead_time_days        INT,
    delivery_terms        TEXT,
    note                  TEXT,

    created_by            UUID NOT NULL,
    verified_by           UUID,
    verified_at           TIMESTAMPTZ,
    accepted_by           UUID,
    accepted_at           TIMESTAMPTZ,
    archived_by           UUID,
    archived_at           TIMESTAMPTZ,
    archive_reason        TEXT,
    cloned_from_id        UUID REFERENCES public.supplier_quotations(supplier_quotation_id) ON DELETE RESTRICT,
    version               INT NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sq_status CHECK (status IN ('DRAFT', 'ACTIVE', 'ACCEPTED', 'ARCHIVED')),
    CONSTRAINT chk_sq_vat CHECK (vat_rate IS NULL OR (vat_rate >= 0 AND vat_rate <= 100)),
    CONSTRAINT chk_sq_vat_required CHECK (NOT price_includes_vat OR vat_rate IS NOT NULL),
    CONSTRAINT chk_sq_dates CHECK (valid_until IS NULL OR valid_until >= quotation_date)
);

CREATE UNIQUE INDEX uq_sq_supplier_quote_no
    ON public.supplier_quotations (supplier_id, LOWER(TRIM(supplier_quote_no)))
    WHERE supplier_quote_no IS NOT NULL AND status <> 'ARCHIVED';

CREATE INDEX idx_sq_supplier_status ON public.supplier_quotations (supplier_id, status, valid_until);
CREATE INDEX idx_sq_rfq_id ON public.supplier_quotations (rfq_id);

CREATE TABLE public.supplier_quotation_attachments (
    attachment_id         UUID PRIMARY KEY,
    supplier_quotation_id UUID NOT NULL REFERENCES public.supplier_quotations(supplier_quotation_id) ON DELETE RESTRICT,
    object_key            VARCHAR(512) NOT NULL,
    file_name             VARCHAR(255) NOT NULL,
    mime_type             VARCHAR(128) NOT NULL,
    file_size             BIGINT NOT NULL,
    uploaded_by           UUID NOT NULL,
    uploaded_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_sqa_quotation_id ON public.supplier_quotation_attachments (supplier_quotation_id);

CREATE TABLE public.supplier_quotation_items (
    supplier_quotation_item_id UUID PRIMARY KEY,
    supplier_quotation_id      UUID NOT NULL REFERENCES public.supplier_quotations(supplier_quotation_id) ON DELETE RESTRICT,
    rfq_item_id                UUID REFERENCES public.quotation_request_items(rfq_item_id) ON DELETE RESTRICT,
    variant_id                 UUID REFERENCES public.product_variants(variant_id) ON DELETE RESTRICT,

    supplier_item_code         VARCHAR(100),
    supplier_item_name         VARCHAR(255) NOT NULL,
    uom                        VARCHAR(50) NOT NULL,
    conversion_factor          NUMERIC(12,4) NOT NULL DEFAULT 1.0000,
    min_qty                    NUMERIC(12,2) NOT NULL DEFAULT 1.00,
    unit_price                 NUMERIC(15,4) NOT NULL,
    lead_time_days             INT,
    note                       TEXT,
    sort_order                 INT NOT NULL DEFAULT 0,

    CONSTRAINT chk_sqi_conversion CHECK (conversion_factor > 0),
    CONSTRAINT chk_sqi_min_qty CHECK (min_qty > 0),
    CONSTRAINT chk_sqi_unit_price CHECK (unit_price >= 0)
);

CREATE UNIQUE INDEX uq_sqi_quotation_variant_min_qty
    ON public.supplier_quotation_items (supplier_quotation_id, variant_id, min_qty)
    WHERE variant_id IS NOT NULL;
CREATE INDEX idx_sqi_quotation_id ON public.supplier_quotation_items (supplier_quotation_id);
