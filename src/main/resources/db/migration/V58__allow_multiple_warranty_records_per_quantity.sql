-- V58: Cho phép cấp nhiều thẻ bảo hành không theo dõi serial trên cùng một dòng đơn hàng theo số lượng (quantity > 1)
DROP INDEX IF EXISTS public.uq_warranty_active_noserial_delivery;
