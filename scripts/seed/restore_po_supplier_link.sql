-- Restore only the missing link evidenced by this completed seed order.
-- Does not change inventory, prices or existing supplier links.
INSERT INTO supplier_products (supplier_id, product_id, created_at)
SELECT DISTINCT p.supplier_id, v.product_id, COALESCE(p.confirmed_at, p.created_at)
FROM purchase_orders p
JOIN purchase_order_items i USING (purchase_order_id)
JOIN product_variants v USING (variant_id)
JOIN products pr ON pr.product_id = v.product_id
JOIN suppliers s ON s.supplier_id = p.supplier_id
WHERE p.po_code = 'PO-202611-002' AND p.status = 'COMPLETED'
  AND s.supplier_code = 'SUP-TOTO-02' AND s.status = 'ACTIVE'
  AND v.sku = 'TOTO-CS886-W'
ON CONFLICT (supplier_id, product_id) DO NOTHING
RETURNING supplier_id, product_id;
