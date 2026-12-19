-- Do not infer approvals for historical requests.
ALTER TABLE public.order_modification_requests ADD COLUMN approved_order_total NUMERIC(15,2);
ALTER TABLE public.order_modification_request_items ADD COLUMN approved_unit_price NUMERIC(15,2);
ALTER TABLE public.order_modification_request_items ADD COLUMN approved_sku VARCHAR(100);
ALTER TABLE public.order_modification_request_items ADD COLUMN approved_product_name VARCHAR(255);
ALTER TABLE public.order_modification_request_items ADD COLUMN approved_variant_name VARCHAR(255);
