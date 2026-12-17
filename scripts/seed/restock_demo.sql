-- Test fixture for the 100-product seed. Never run on a live warehouse.
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
    IF current_database() NOT IN ('aqs', 'aqs_check') OR (SELECT count(*) FROM products) <> 100
       OR (SELECT count(*) FROM product_variants) <> 96 THEN
        RAISE EXCEPTION 'Expected isolated aqs test database with 100 products and 96 variants';
    END IF;
END $$;

-- One out-of-stock SKU with no prior stock movements.
UPDATE inventories i SET on_hand_qty = 0
FROM product_variants v
WHERE i.variant_id = v.variant_id AND v.sku = 'SP000195'
  AND i.warehouse_code = 'WH_MAIN' AND i.reserved_qty = 0 AND i.on_hand_qty = 4
  AND NOT EXISTS (SELECT 1 FROM stock_movements m WHERE m.variant_id = v.variant_id)
  AND NOT EXISTS (SELECT 1 FROM purchase_order_items x WHERE x.variant_id = v.variant_id);

-- Two alternative suppliers for a lighting SKU in the demo.
INSERT INTO supplier_products (supplier_id, product_id, created_at)
SELECT s.supplier_id, v.product_id, now()
FROM suppliers s CROSS JOIN product_variants v
WHERE s.supplier_code = 'SUP-TLC' AND v.sku = 'SP008021'
ON CONFLICT (supplier_id, product_id) DO NOTHING;

-- Illustrative lighting suppliers and prices for the disposable demo only.
INSERT INTO supplier_products (supplier_id, product_id, last_supply_price, created_at)
SELECT s.supplier_id, v.product_id, v.cost_price, now()
FROM (VALUES ('SP000195','SUP-TLC'), ('SP007913','SUP-TLC'),
             ('SP007937','SUP-RANGDONG'), ('SP008040','SUP-RANGDONG'),
             ('SP008087','SUP-TLC')) demo(sku, code)
JOIN product_variants v ON v.sku = demo.sku
JOIN suppliers s ON s.supplier_code = demo.code
WHERE v.cost_price > 0
ON CONFLICT (supplier_id, product_id) DO NOTHING;

-- Smaller replenishment targets for bulky and high-cost demo SKUs.
UPDATE inventories i SET maximum_qty = demo.target
FROM (VALUES ('SP008283', 8), ('SP008225', 10), ('SP007814', 8),
             ('SP008093', 10), ('SP007872', 12), ('SP008007', 15)) demo(sku, target)
JOIN product_variants v ON v.sku = demo.sku
WHERE i.variant_id = v.variant_id AND i.warehouse_code = 'WH_MAIN'
  AND i.maximum_qty = 100 AND i.minimum_qty = 5 AND i.on_hand_qty <= 5;
COMMIT;
