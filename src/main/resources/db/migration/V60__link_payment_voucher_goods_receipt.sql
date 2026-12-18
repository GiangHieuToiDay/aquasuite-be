ALTER TABLE payment_vouchers ADD COLUMN source_goods_receipt_id UUID REFERENCES goods_receipts(goods_receipt_id);
CREATE UNIQUE INDEX uq_active_voucher_goods_receipt ON payment_vouchers(source_goods_receipt_id) WHERE source_goods_receipt_id IS NOT NULL AND status NOT IN ('REJECTED', 'CANCELLED', 'VOIDED');
