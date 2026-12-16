-- name: MarkEventProcessed :execrows
INSERT INTO processed_events (event_id)
VALUES ($1)
ON CONFLICT (event_id) DO NOTHING;

-- name: InsertUserTransaction :exec
INSERT INTO user_transactions (
    id, journal_id, payment_order_id, saving_book_id, user_id, account_number,
    direction, rail_type, amount_vnd, fee_vnd, interest_vnd, balance_after_vnd,
    counterparty_bank, counterparty_acc, counterparty_name, category, note,
    initiated_by, occurred_at
)
VALUES (
    $1, $2, $3, $4, $5, $6,
    $7, $8, $9, $10, $11, $12,
    $13, $14, $15, $16, $17,
    $18, $19
)
ON CONFLICT (journal_id, user_id, direction) DO NOTHING;

-- name: SearchUserTransactions :many
SELECT id, journal_id, payment_order_id, saving_book_id, user_id, account_number,
       direction, rail_type, amount_vnd, fee_vnd, interest_vnd, balance_after_vnd,
       counterparty_bank, counterparty_acc, counterparty_name, category, note,
       initiated_by, occurred_at
FROM user_transactions
WHERE user_id = $1
  AND ($2::TEXT = '' OR category = $2)
  AND ($3::TEXT = '' OR note ILIKE '%' || $3 || '%' OR counterparty_name ILIKE '%' || $3 || '%')
ORDER BY occurred_at DESC
LIMIT $4;

-- name: GetCashflowByCategory :many
SELECT category,
       COALESCE(SUM(CASE WHEN direction = 'OUT' THEN amount_vnd + fee_vnd ELSE 0 END), 0)::BIGINT AS total_spent_vnd,
       COALESCE(SUM(CASE WHEN direction = 'IN' THEN amount_vnd + interest_vnd ELSE 0 END), 0)::BIGINT AS total_income_vnd
FROM user_transactions
WHERE user_id = $1
  AND occurred_at >= $2
  AND occurred_at < $3
GROUP BY category
ORDER BY total_spent_vnd DESC;

-- name: InsertAuditLog :exec
INSERT INTO audit_logs (id, user_id, actor, action, metadata)
VALUES ($1, $2, $3, $4, $5);
