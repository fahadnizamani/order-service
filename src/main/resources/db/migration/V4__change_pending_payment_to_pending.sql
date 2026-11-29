UPDATE orders
SET status = 'PENDING'
WHERE status = 'PENDING_PAYMENT';