-- Pha 2 (PR 6): Hợp đồng nguyên tắc NCC, dòng giá hợp đồng, phụ lục & tệp đính kèm

CREATE TABLE public.supplier_contracts (
    supplier_contract_id UUID PRIMARY KEY,
    contract_code        VARCHAR(100) NOT NULL UNIQUE,
    contract_no          VARCHAR(100),
    supplier_id          UUID NOT NULL REFERENCES public.suppliers(supplier_id) ON DELETE RESTRICT,
    status               VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    signed_date          DATE,
    effective_from       DATE NOT NULL,
    effective_to         DATE NOT NULL,
    commitment_type      VARCHAR(32) NOT NULL DEFAULT 'NONE',
    payment_type         VARCHAR(32) NOT NULL DEFAULT 'NET_DAYS',
    payment_days         INT,
    payment_due_date     DATE,
    payment_note         TEXT,
    currency             VARCHAR(10) NOT NULL DEFAULT 'VND',
    price_includes_vat   BOOLEAN NOT NULL DEFAULT FALSE,
    vat_rate             NUMERIC(5,2),
    max_total_amount     NUMERIC(15,2),
    delivery_terms       TEXT,
    note                 TEXT,
    source_quotation_id  UUID REFERENCES public.supplier_quotations(supplier_quotation_id) ON DELETE RESTRICT,
    previous_contract_id UUID REFERENCES public.supplier_contracts(supplier_contract_id) ON DELETE RESTRICT,
    created_by           UUID NOT NULL,
    verified_by          UUID,
    verified_at          TIMESTAMPTZ,
    terminated_by        UUID,
    terminated_at        TIMESTAMPTZ,
    terminate_reason     TEXT,
    archived_by          UUID,
    archived_at          TIMESTAMPTZ,
    archive_reason       TEXT,
    version              INT NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sc_status   CHECK (status IN ('DRAFT', 'ACTIVE', 'TERMINATED', 'ARCHIVED')),
    CONSTRAINT chk_sc_commit   CHECK (commitment_type IN ('NONE', 'COMMITTED')),
    CONSTRAINT chk_sc_paytype  CHECK (payment_type IN ('ON_DELIVERY', 'NET_DAYS', 'SETTLE_BY_DATE')),
    CONSTRAINT chk_sc_pay_days CHECK (payment_type <> 'NET_DAYS' OR (payment_days IS NOT NULL AND payment_days >= 0)),
    CONSTRAINT chk_sc_pay_date CHECK (payment_type <> 'SETTLE_BY_DATE' OR payment_due_date IS NOT NULL),
    CONSTRAINT chk_sc_dates    CHECK (effective_to >= effective_from),
    CONSTRAINT chk_sc_vat      CHECK (vat_rate IS NULL OR (vat_rate >= 0 AND vat_rate <= 100)),
    CONSTRAINT chk_sc_vat_req  CHECK (NOT price_includes_vat OR vat_rate IS NOT NULL),
    CONSTRAINT chk_sc_cap      CHECK (max_total_amount IS NULL OR max_total_amount > 0)
);

CREATE UNIQUE INDEX uq_sc_supplier_contract_no
    ON public.supplier_contracts (supplier_id, LOWER(TRIM(contract_no)))
    WHERE contract_no IS NOT NULL AND status <> 'ARCHIVED';

CREATE INDEX idx_sc_supplier_status ON public.supplier_contracts (supplier_id, status, effective_to);

CREATE TABLE public.supplier_contract_items (
    supplier_contract_item_id UUID PRIMARY KEY,
    supplier_contract_id      UUID NOT NULL REFERENCES public.supplier_contracts(supplier_contract_id) ON DELETE RESTRICT,
    variant_id                UUID NOT NULL REFERENCES public.product_variants(variant_id) ON DELETE RESTRICT,
    supplier_item_code        VARCHAR(100),
    supplier_item_name        VARCHAR(255),
    uom                       VARCHAR(50) NOT NULL,
    conversion_factor         NUMERIC(12,4) NOT NULL DEFAULT 1.0000,
    unit_price                NUMERIC(15,4) NOT NULL,
    contract_qty              NUMERIC(12,2),
    note                      TEXT,
    sort_order                INT NOT NULL DEFAULT 0,

    CONSTRAINT uq_sci_contract_variant UNIQUE (supplier_contract_id, variant_id),
    CONSTRAINT chk_sci_conv  CHECK (conversion_factor > 0),
    CONSTRAINT chk_sci_price CHECK (unit_price >= 0),
    CONSTRAINT chk_sci_qty   CHECK (contract_qty IS NULL OR contract_qty > 0)
);

CREATE INDEX idx_sci_variant ON public.supplier_contract_items (variant_id);

CREATE TABLE public.supplier_contract_amendments (
    amendment_id              UUID PRIMARY KEY,
    supplier_contract_id      UUID NOT NULL REFERENCES public.supplier_contracts(supplier_contract_id) ON DELETE RESTRICT,
    supplier_contract_item_id UUID REFERENCES public.supplier_contract_items(supplier_contract_item_id) ON DELETE RESTRICT,
    field_name                VARCHAR(64) NOT NULL,
    old_value                 TEXT,
    new_value                 TEXT,
    reason                    TEXT NOT NULL,
    created_by                UUID NOT NULL,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sca_field CHECK (field_name IN ('EFFECTIVE_TO', 'MAX_TOTAL_AMOUNT', 'ITEM_CONTRACT_QTY'))
);

CREATE INDEX idx_sca_contract ON public.supplier_contract_amendments (supplier_contract_id);

CREATE TABLE public.supplier_contract_attachments (
    attachment_id        UUID PRIMARY KEY,
    supplier_contract_id UUID NOT NULL REFERENCES public.supplier_contracts(supplier_contract_id) ON DELETE RESTRICT,
    amendment_id         UUID REFERENCES public.supplier_contract_amendments(amendment_id) ON DELETE RESTRICT,
    kind                 VARCHAR(16) NOT NULL DEFAULT 'CONTRACT',
    object_key           VARCHAR(512) NOT NULL,
    file_name            VARCHAR(255) NOT NULL,
    mime_type            VARCHAR(128) NOT NULL,
    file_size            BIGINT NOT NULL,
    uploaded_by          UUID NOT NULL,
    uploaded_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sctt_kind CHECK (kind IN ('CONTRACT', 'AMENDMENT'))
);

CREATE INDEX idx_sctt_contract ON public.supplier_contract_attachments (supplier_contract_id);
