-- Run after a load test as the database owner. The first three queries must return no rows, the last one 0.
SELECT tenant_id, variant_id, available FROM inventory WHERE available < 0 OR reserved < 0;

SELECT i.tenant_id, i.variant_id, i.reserved, COALESCE(SUM(r.quantity), 0) AS held
FROM inventory i
LEFT JOIN stock_reservations r
  ON r.tenant_id = i.tenant_id AND r.variant_id = i.variant_id AND r.status = 'HELD'
GROUP BY i.tenant_id, i.variant_id, i.reserved
HAVING i.reserved <> COALESCE(SUM(r.quantity), 0);

SELECT tenant_id, customer_id, idempotency_key, count(*)
FROM orders GROUP BY tenant_id, customer_id, idempotency_key HAVING count(*) > 1;

SELECT count(*) AS stuck_events FROM outbox_events WHERE published_at IS NULL AND created_at < now() - interval '1 minute';
