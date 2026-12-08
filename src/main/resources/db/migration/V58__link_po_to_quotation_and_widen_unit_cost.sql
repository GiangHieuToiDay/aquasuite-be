-- PR 5: Nối PO <-> Báo giá NCC, tối đa 1 PO hiệu lực / báo giá, nới unit_cost lên NUMERIC(19,4) (giữ đủ 15 chữ số phần nguyên của NUMERIC(15,2) + 4 chữ số thập phân)

ALTER TABLE public.purchase_orders
    ADD COLUMN IF NOT EXISTS supplier_quotation_id UUID
        REFERENCES public.supplier_quotations(supplier_quotation_id) ON DELETE RESTRICT;

CREATE UNIQUE INDEX IF NOT EXISTS uq_po_active_per_quotation
    ON public.purchase_orders (supplier_quotation_id)
    WHERE supplier_quotation_id IS NOT NULL AND status <> 'CANCELLED';

CREATE INDEX IF NOT EXISTS idx_po_supplier_quotation_id
    ON public.purchase_orders (supplier_quotation_id);

ALTER TABLE public.purchase_order_items
    ADD COLUMN IF NOT EXISTS source_quotation_item_id UUID
        REFERENCES public.supplier_quotation_items(supplier_quotation_item_id) ON DELETE RESTRICT,
    ADD COLUMN IF NOT EXISTS price_source VARCHAR(32) NOT NULL DEFAULT 'MANUAL';

ALTER TABLE public.purchase_order_items
    ADD CONSTRAINT chk_poi_price_source CHECK (price_source IN ('MANUAL', 'QUOTATION', 'CONTRACT'));

ALTER TABLE public.purchase_order_items
    ALTER COLUMN unit_cost TYPE NUMERIC(19,4);

ALTER TABLE public.goods_receipt_items
    ALTER COLUMN unit_cost TYPE NUMERIC(19,4);

ALTER TABLE public.supplier_products
    ALTER COLUMN last_supply_price TYPE NUMERIC(19,4);
