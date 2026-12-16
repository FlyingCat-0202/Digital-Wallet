-- Migration 000001: Initialize identity_db schema for Member 2 (identity-service)

CREATE TABLE IF NOT EXISTS users (
    id                UUID PRIMARY KEY,
    email             VARCHAR(150) UNIQUE NOT NULL,
    phone             VARCHAR(20) UNIQUE NOT NULL,
    password_hash     TEXT NOT NULL,
    pin_hash          TEXT,
    full_name         VARCHAR(100) NOT NULL,
    kyc_status        VARCHAR(20) NOT NULL DEFAULT 'VERIFIED'
                      CHECK (kyc_status IN ('PENDING', 'VERIFIED', 'REJECTED')),
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'LOCKED', 'CLOSED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id                UUID PRIMARY KEY,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash        CHAR(64) UNIQUE NOT NULL,
    expires_at        TIMESTAMPTZ NOT NULL,
    revoked_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user_active
    ON refresh_tokens (user_id)
    WHERE revoked_at IS NULL;

CREATE TABLE IF NOT EXISTS beneficiaries (
    id                    UUID PRIMARY KEY,
    user_id               UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    alias_name            VARCHAR(100) NOT NULL,
    full_name             VARCHAR(100) NOT NULL,
    bank_code             VARCHAR(20) NOT NULL DEFAULT 'INTERNAL',
    target_account_number VARCHAR(30) NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, bank_code, target_account_number)
);
CREATE INDEX IF NOT EXISTS idx_beneficiaries_user ON beneficiaries (user_id, created_at DESC);
