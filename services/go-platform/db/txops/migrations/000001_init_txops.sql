-- Migration 000001: Initialize tx_read_db schema for Member 2 (transaction-ops-service)
-- Supports payment rails (INTERNAL, NAPAS_247, NAPAS_INBOUND, CARD_POS) and term-deposit saving rails (SAVING_OPEN, SAVING_SETTLE).

CREATE TABLE IF NOT EXISTS processed_events (
    event_id          VARCHAR(100) PRIMARY KEY,
    processed_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS user_transactions (
    id                UUID PRIMARY KEY,
    journal_id        UUID NOT NULL,
    payment_order_id  UUID,
    saving_book_id    UUID,
    user_id           UUID NOT NULL,
    account_number    VARCHAR(30) NOT NULL,
    direction         VARCHAR(5) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    rail_type         VARCHAR(20) NOT NULL
                      CHECK (rail_type IN ('INTERNAL', 'NAPAS_247', 'NAPAS_INBOUND', 'CARD_POS', 'SAVING_OPEN', 'SAVING_SETTLE')),
    amount_vnd        BIGINT NOT NULL CHECK (amount_vnd > 0),
    fee_vnd           BIGINT NOT NULL DEFAULT 0 CHECK (fee_vnd >= 0),
    interest_vnd      BIGINT NOT NULL DEFAULT 0 CHECK (interest_vnd >= 0),
    balance_after_vnd BIGINT NOT NULL,
    counterparty_bank VARCHAR(20),
    counterparty_acc  VARCHAR(30),
    counterparty_name VARCHAR(100),
    category          VARCHAR(30) NOT NULL
                      CHECK (category IN ('FOOD', 'HOUSING', 'SHOPPING', 'TRANSFER', 'SAVING', 'UTILITIES', 'FEE')),
    note              TEXT,
    initiated_by      VARCHAR(20) NOT NULL,
    occurred_at       TIMESTAMPTZ NOT NULL,
    UNIQUE (journal_id, user_id, direction)
);
CREATE INDEX IF NOT EXISTS idx_user_tx_timeline ON user_transactions (user_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_user_tx_category ON user_transactions (user_id, category, occurred_at DESC);

CREATE TABLE IF NOT EXISTS audit_logs (
    id                UUID PRIMARY KEY,
    user_id           UUID,
    actor             VARCHAR(30) NOT NULL,
    action            VARCHAR(50) NOT NULL,
    metadata          JSONB NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_audit_logs_user_created ON audit_logs (user_id, created_at DESC);
