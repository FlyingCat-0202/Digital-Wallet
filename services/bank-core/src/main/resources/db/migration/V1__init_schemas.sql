CREATE SCHEMA IF NOT EXISTS ledger;
CREATE SCHEMA IF NOT EXISTS payment;
CREATE SCHEMA IF NOT EXISTS risk;
CREATE SCHEMA IF NOT EXISTS products;

-- ============================================================================
-- 1. SCHEMA: LEDGER
-- ============================================================================
CREATE TABLE ledger.accounts (
    id                UUID PRIMARY KEY,
    user_id           UUID,
    account_number    VARCHAR(30) UNIQUE NOT NULL,
    holder_name       VARCHAR(100) NOT NULL,
    account_type      VARCHAR(30) NOT NULL DEFAULT 'CASA'
                      CHECK (account_type IN (
                          'CASA',
                          'SYSTEM_TREASURY',
                          'SYSTEM_NAPAS_CLEARING',
                          'SYSTEM_CARD_CLEARING',
                          'SYSTEM_FEE_REVENUE'
                      )),
    shard_index       SMALLINT CHECK (shard_index IS NULL OR (shard_index >= 0 AND shard_index < 16)),
    currency          CHAR(3) NOT NULL DEFAULT 'VND',
    ledger_balance    BIGINT NOT NULL DEFAULT 0,
    held_balance      BIGINT NOT NULL DEFAULT 0,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_casa_balances CHECK (
        account_type <> 'CASA'
        OR (held_balance >= 0 AND ledger_balance >= held_balance)
    )
);

CREATE UNIQUE INDEX idx_accounts_casa_user
    ON ledger.accounts (user_id)
    WHERE account_type = 'CASA';
CREATE UNIQUE INDEX idx_accounts_system_shard
    ON ledger.accounts (account_type, shard_index)
    WHERE shard_index IS NOT NULL;

CREATE TABLE ledger.holds (
    id                UUID PRIMARY KEY,
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    reference_type    VARCHAR(30) NOT NULL CHECK (reference_type IN ('NAPAS_OUT', 'CARD_POS_AUTH')),
    reference_id      UUID NOT NULL,
    amount_vnd        BIGINT NOT NULL CHECK (amount_vnd > 0),
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'CAPTURED', 'RELEASED', 'EXPIRED')),
    expires_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at       TIMESTAMPTZ,
    UNIQUE (reference_type, reference_id)
);
CREATE INDEX idx_holds_account_active ON ledger.holds (account_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_holds_expiry ON ledger.holds (expires_at) WHERE status = 'ACTIVE' AND expires_at IS NOT NULL;

CREATE TABLE ledger.journal_entries (
    id                UUID PRIMARY KEY,
    reference_type    VARCHAR(30) NOT NULL
                      CHECK (reference_type IN (
                          'TREASURY_FUNDING', 'INTERNAL_TRANSFER',
                          'NAPAS_OUT', 'NAPAS_IN', 'CARD_POS_CAPTURE'
                      )),
    reference_id      UUID NOT NULL,
    description       TEXT,
    initiated_by      VARCHAR(20) NOT NULL DEFAULT 'USER_UI'
                      CHECK (initiated_by IN ('USER_UI', 'AI_COPILOT', 'WEBHOOK', 'RECON_WORKER', 'SYSTEM_SEED')),
    created_xid       xid8 NOT NULL DEFAULT pg_current_xact_id(),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (reference_type, reference_id)
);

CREATE TABLE ledger.ledger_postings (
    id                UUID PRIMARY KEY,
    journal_id        UUID NOT NULL REFERENCES ledger.journal_entries(id),
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    entry_type        VARCHAR(10) NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount            BIGINT NOT NULL,
    balance_after     BIGINT NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_posting_sign CHECK (
        (entry_type = 'DEBIT'  AND amount < 0) OR
        (entry_type = 'CREDIT' AND amount > 0)
    )
);
CREATE INDEX idx_postings_journal_id ON ledger.ledger_postings (journal_id);
CREATE INDEX idx_postings_account_created ON ledger.ledger_postings (account_id, created_at DESC);

-- Trigger 1: Prevent UPDATE/DELETE on journal_entries and ledger_postings
CREATE OR REPLACE FUNCTION ledger.prevent_ledger_mutation() RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Ledger tables are strictly append-only; UPDATE/DELETE is forbidden on %', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_entries_immutable
    BEFORE UPDATE OR DELETE ON ledger.journal_entries
    FOR EACH ROW EXECUTE FUNCTION ledger.prevent_ledger_mutation();

CREATE TRIGGER trg_ledger_postings_immutable
    BEFORE UPDATE OR DELETE ON ledger.ledger_postings
    FOR EACH ROW EXECUTE FUNCTION ledger.prevent_ledger_mutation();

-- Trigger 2: Prevent inserting postings into a previously committed journal
CREATE OR REPLACE FUNCTION ledger.enforce_posting_same_tx() RETURNS TRIGGER AS $$
DECLARE
    v_journal_xid xid8;
BEGIN
    SELECT created_xid INTO v_journal_xid
      FROM ledger.journal_entries
     WHERE id = NEW.journal_id;

    IF v_journal_xid IS DISTINCT FROM pg_current_xact_id() THEN
        RAISE EXCEPTION 'Cannot append postings to a previously committed journal %', NEW.journal_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_postings_same_tx
    BEFORE INSERT ON ledger.ledger_postings
    FOR EACH ROW EXECUTE FUNCTION ledger.enforce_posting_same_tx();

-- Trigger 3: Verify once per journal on COMMIT (count >= 2 and sum = 0)
CREATE OR REPLACE FUNCTION ledger.assert_journal_balanced_on_commit() RETURNS TRIGGER AS $$
DECLARE
    v_sum   BIGINT;
    v_count INT;
BEGIN
    SELECT COALESCE(SUM(amount), 0), COUNT(*)
      INTO v_sum, v_count
      FROM ledger.ledger_postings
     WHERE journal_id = NEW.id;

    IF v_count < 2 OR v_sum <> 0 THEN
        RAISE EXCEPTION 'Unbalanced or empty journal %: postings_count=%, sum=%', NEW.id, v_count, v_sum;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_assert_journal_balanced
    AFTER INSERT ON ledger.journal_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION ledger.assert_journal_balanced_on_commit();

CREATE TABLE ledger.outbox_events (
    id                UUID PRIMARY KEY,
    aggregate_id      UUID NOT NULL,
    event_type        VARCHAR(50) NOT NULL,
    payload           JSONB NOT NULL,
    retry_count       INT NOT NULL DEFAULT 0,
    published_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_outbox_unpublished
    ON ledger.outbox_events (created_at ASC)
    WHERE published_at IS NULL;

-- ============================================================================
-- 2. SCHEMA: PAYMENT
-- ============================================================================
CREATE TABLE payment.idempotency_keys (
    user_id           UUID NOT NULL,
    idempotency_key   VARCHAR(100) NOT NULL,
    request_hash      CHAR(64) NOT NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS'
                      CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),
    response_code     INT,
    response_body     JSONB,
    locked_until      TIMESTAMPTZ NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, idempotency_key)
);

CREATE TABLE payment.pending_actions (
    id                UUID PRIMARY KEY,
    user_id           UUID NOT NULL,
    action_type       VARCHAR(30) NOT NULL
                      CHECK (action_type IN ('TRANSFER_INTERNAL', 'TRANSFER_NAPAS', 'TOGGLE_CARD', 'UPDATE_CARD_LIMIT')),
    payload_json      JSONB NOT NULL,
    display_summary   JSONB NOT NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'PENDING_PIN'
                      CHECK (status IN ('PENDING_PIN', 'EXECUTING', 'EXECUTED', 'FAILED', 'EXPIRED', 'CANCELLED')),
    execution_result  JSONB,
    source            VARCHAR(20) NOT NULL DEFAULT 'AI_COPILOT',
    expires_at        TIMESTAMPTZ NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_pending_actions_user ON payment.pending_actions (user_id, created_at DESC);

CREATE TABLE payment.payment_orders (
    id                          UUID PRIMARY KEY,
    user_id                     UUID NOT NULL,
    account_id                  UUID NOT NULL REFERENCES ledger.accounts(id),
    direction                   VARCHAR(5) NOT NULL CHECK (direction IN ('OUT', 'IN')),
    rail_type                   VARCHAR(20) NOT NULL
                                CHECK (rail_type IN ('INTERNAL', 'NAPAS_247', 'NAPAS_INBOUND', 'CARD_POS')),
    counterparty_bank_code      VARCHAR(20),
    counterparty_account_number VARCHAR(30) NOT NULL,
    counterparty_account_name   VARCHAR(100) NOT NULL,
    amount_vnd                  BIGINT NOT NULL CHECK (amount_vnd > 0),
    fee_vnd                     BIGINT NOT NULL DEFAULT 0 CHECK (fee_vnd >= 0),
    usage_date                  DATE NOT NULL,
    status                      VARCHAR(25) NOT NULL
                                CHECK (status IN ('INITIATED', 'FUNDS_HELD', 'SETTLED', 'REVERSED', 'FAILED', 'UNKNOWN_RECON')),
    external_trace_id           VARCHAR(100) UNIQUE,
    card_id                     UUID,
    failure_reason              TEXT,
    note                        TEXT,
    initiated_by                VARCHAR(20) NOT NULL DEFAULT 'USER_UI',
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_payment_orders_recon
    ON payment.payment_orders (updated_at ASC)
    WHERE status = 'UNKNOWN_RECON';
CREATE INDEX idx_payment_orders_user ON payment.payment_orders (user_id, created_at DESC);

CREATE TABLE payment.webhook_events (
    webhook_id        VARCHAR(100) PRIMARY KEY,
    source            VARCHAR(30) NOT NULL,
    event_type        VARCHAR(50) NOT NULL,
    received_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 3. SCHEMA: RISK & 4. SCHEMA: PRODUCTS
-- ============================================================================
CREATE TABLE risk.account_limits (
    account_id        UUID PRIMARY KEY REFERENCES ledger.accounts(id),
    per_tx_limit_vnd  BIGINT NOT NULL DEFAULT 50000000 CHECK (per_tx_limit_vnd > 0),
    daily_limit_vnd   BIGINT NOT NULL DEFAULT 200000000 CHECK (daily_limit_vnd > 0),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE risk.daily_usage (
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    usage_date        DATE NOT NULL,
    used_amount_vnd   BIGINT NOT NULL DEFAULT 0 CHECK (used_amount_vnd >= 0),
    PRIMARY KEY (account_id, usage_date)
);

CREATE TABLE products.virtual_cards (
    id                UUID PRIMARY KEY,
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    user_id           UUID NOT NULL,
    masked_pan        VARCHAR(19) NOT NULL,
    card_token_hash   VARCHAR(128) UNIQUE NOT NULL,
    per_tx_limit_vnd  BIGINT NOT NULL DEFAULT 10000000 CHECK (per_tx_limit_vnd > 0),
    online_enabled    BOOLEAN NOT NULL DEFAULT TRUE,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'LOCKED', 'CLOSED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_virtual_cards_user ON products.virtual_cards (user_id);
