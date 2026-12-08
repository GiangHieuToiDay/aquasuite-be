-- V56: Bổ sung phương thức nhận hàng (fulfillment_method) vào bảng orders để tách bạch luồng Nhận tại quầy (IN_STORE_PICKUP) và Giao hàng (SCHEDULED_DELIVERY)

ALTER TABLE public.orders
    ADD COLUMN IF NOT EXISTS fulfillment_method VARCHAR(32) NOT NULL DEFAULT 'SCHEDULED_DELIVERY';

-- Backfill dữ liệu lịch sử: các đơn bán lẻ tại quầy không có địa chỉ giao nhận được chuẩn hóa sang IN_STORE_PICKUP
UPDATE public.orders
SET fulfillment_method = 'IN_STORE_PICKUP'
WHERE order_channel IN ('COUNTER', 'POS')
  AND order_type = 'RETAIL'
  AND (delivery_address IS NULL OR btrim(delivery_address) = '');

CREATE INDEX IF NOT EXISTS idx_orders_fulfillment_method
    ON public.orders (fulfillment_method);

