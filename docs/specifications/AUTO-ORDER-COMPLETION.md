# Automatic order completion

## Metadata
- Work ID: AUTO-ORDER-COMPLETION
- Owner: repository owner
- Owning module: Sales, with Fulfillment and Finance queries
- Risk: L (money, cross-module state, concurrency)
- Design review: user authorized automatic completion after full delivery and full payment in this conversation.

## Goal and scope
Automatically move PROCESSING orders to COMPLETED when every order line has been delivered and verified receipts cover the order total. Support payment before delivery and delivery before payment. No HTTP changes, schema migration, historical backfill, or frontend changes.

## Actors and security
Existing delivery and payment authorization remains in force. Automatic completion is an internal consequence of those operations; no additional public operation is exposed.

## Business rules
- All active invoices must be ISSUED; preserve the existing invoice guard.
- Order payment status must be PAID and Finance must confirm verified receipts covering the positive order total. Pending receipts do not count.
- Sum only DELIVERED quantities, grouped by order item ID; every ordered line must be covered.
- Empty orders, other order states and orders with pending modification requests do not complete automatically.
- Repeated events are idempotent; completed orders are not reopened.

## Data and migration
Read existing delivery_items/deliveries and Finance receivables. Sales owns the order status update. No migration or existing-data mutation is required.

## Contracts and concurrency
Fulfillment publishes DeliveryCompleted(deliveryId, orderId) inside its transaction. Sales listens after commit in a new transaction, also listening to OrderPaymentRecorded. Both call the common eligibility check while holding the order row lock. Fulfillment provides an aggregate query; Sales does not import fulfillment repositories or entities. Event processing is synchronous after commit; no new durable retry queue is introduced. A failed callback requires a later event or manual completion.

After integration with develop (a93c3cd), the common automatic check lives in the new SalesOrderCompletionService. SalesInvoiceServiceImpl and its legacy dispatch helper remain byte-for-byte as provided by develop; the new listener does not invoke that legacy helper. This preserves develop's reservation integration and constructor without replacement.

## Acceptance and verification
- Full verified payment before delivery leaves PROCESSING until delivery completes.
- Full delivery with an unpaid balance leaves PROCESSING until payment is verified.
- Pending payment does not complete the order.
- Partial delivery cannot satisfy full ordered quantity.
- Integration tests exercise real HTTP operations and PostgreSQL; unit checks cover aggregate guards.
- Rollback: revert the automatic listeners; existing completed statuses are not automatically reversed.
