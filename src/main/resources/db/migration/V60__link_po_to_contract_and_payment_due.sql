-- Pha 2 (PR 7): Nối PO <-> Hợp đồng nguyên tắc, snapshot điều khoản thanh toán & hạn thanh toán GRN

ALTER TABLE public.purchase_orders
    ADD COLUMN IF NOT EXISTS supplier_contract_id UUID
        REFERENCES public.supplier_contracts(supplier_contract_id) ON DELETE RESTRICT,
    ADD COLUMN IF NOT EXISTS payment_type VARCHAR(32),
    ADD COLUMN IF NOT EXISTS payment_days INT,
    ADD COLUMN IF NOT EXISTS payment_due_date DATE;

ALTER TABLE public.purchase_orders
    ADD CONSTRAINT chk_po_single_source CHECK (supplier_quotation_id IS NULL OR supplier_contract_id IS NULL),
    ADD CONSTRAINT chk_po_payment_type CHECK (payment_type IS NULL OR payment_type IN ('ON_DELIVERY', 'NET_DAYS', 'SETTLE_BY_DATE'));

CREATE INDEX IF NOT EXISTS idx_po_supplier_contract ON public.purchase_orders (supplier_contract_id);

ALTER TABLE public.purchase_order_items
    ADD COLUMN IF NOT EXISTS source_contract_item_id UUID
        REFERENCES public.supplier_contract_items(supplier_contract_item_id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_poi_source_contract_item ON public.purchase_order_items (source_contract_item_id);

ALTER TABLE public.goods_receipts
    ADD COLUMN IF NOT EXISTS payment_due_date DATE;
