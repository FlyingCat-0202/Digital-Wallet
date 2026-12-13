-- Seed SYSTEM_TREASURY and 16 shards (0..15) for each system clearing/fee account.

INSERT INTO ledger.accounts (id, user_id, account_number, holder_name, account_type, shard_index, currency, status)
VALUES (gen_random_uuid(), NULL, 'SYS_TREASURY', 'SYSTEM TREASURY', 'SYSTEM_TREASURY', NULL, 'VND', 'ACTIVE')
ON CONFLICT (account_number) DO NOTHING;

INSERT INTO ledger.accounts (id, user_id, account_number, holder_name, account_type, shard_index, currency, status)
SELECT gen_random_uuid(),
       NULL,
       'SYS_NAPAS_' || LPAD(s::TEXT, 2, '0'),
       'SYSTEM NAPAS CLEARING SHARD ' || LPAD(s::TEXT, 2, '0'),
       'SYSTEM_NAPAS_CLEARING',
       s::SMALLINT,
       'VND',
       'ACTIVE'
FROM generate_series(0, 15) AS s
ON CONFLICT (account_number) DO NOTHING;

INSERT INTO ledger.accounts (id, user_id, account_number, holder_name, account_type, shard_index, currency, status)
SELECT gen_random_uuid(),
       NULL,
       'SYS_CARD_' || LPAD(s::TEXT, 2, '0'),
       'SYSTEM CARD CLEARING SHARD ' || LPAD(s::TEXT, 2, '0'),
       'SYSTEM_CARD_CLEARING',
       s::SMALLINT,
       'VND',
       'ACTIVE'
FROM generate_series(0, 15) AS s
ON CONFLICT (account_number) DO NOTHING;

INSERT INTO ledger.accounts (id, user_id, account_number, holder_name, account_type, shard_index, currency, status)
SELECT gen_random_uuid(),
       NULL,
       'SYS_FEE_' || LPAD(s::TEXT, 2, '0'),
       'SYSTEM FEE REVENUE SHARD ' || LPAD(s::TEXT, 2, '0'),
       'SYSTEM_FEE_REVENUE',
       s::SMALLINT,
       'VND',
       'ACTIVE'
FROM generate_series(0, 15) AS s
ON CONFLICT (account_number) DO NOTHING;
