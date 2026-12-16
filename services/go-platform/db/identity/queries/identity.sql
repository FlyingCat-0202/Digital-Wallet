-- name: CreateUser :one
INSERT INTO users (id, email, phone, password_hash, full_name)
VALUES ($1, $2, $3, $4, $5)
RETURNING id, email, phone, full_name, kyc_status, status, created_at;

-- name: GetUserByEmail :one
SELECT id, email, phone, password_hash, pin_hash, full_name, kyc_status, status, created_at
FROM users
WHERE email = $1;

-- name: GetUserByID :one
SELECT id, email, phone, password_hash, pin_hash, full_name, kyc_status, status, created_at
FROM users
WHERE id = $1;

-- name: UpdateUserPinHash :exec
UPDATE users
SET pin_hash = $2, updated_at = NOW()
WHERE id = $1;

-- name: CreateRefreshToken :exec
INSERT INTO refresh_tokens (id, user_id, token_hash, expires_at)
VALUES ($1, $2, $3, $4);

-- name: GetRefreshTokenByHash :one
SELECT id, user_id, token_hash, expires_at, revoked_at, created_at
FROM refresh_tokens
WHERE token_hash = $1;

-- name: RevokeRefreshToken :exec
UPDATE refresh_tokens
SET revoked_at = NOW()
WHERE id = $1 AND revoked_at IS NULL;

-- name: RevokeAllUserRefreshTokens :exec
UPDATE refresh_tokens
SET revoked_at = NOW()
WHERE user_id = $1 AND revoked_at IS NULL;

-- name: CreateBeneficiary :one
INSERT INTO beneficiaries (id, user_id, alias_name, full_name, bank_code, target_account_number)
VALUES ($1, $2, $3, $4, $5, $6)
RETURNING id, user_id, alias_name, full_name, bank_code, target_account_number, created_at;

-- name: SearchBeneficiaries :many
SELECT id, user_id, alias_name, full_name, bank_code, target_account_number, created_at
FROM beneficiaries
WHERE user_id = $1
  AND (alias_name ILIKE '%' || $2 || '%' OR full_name ILIKE '%' || $2 || '%')
ORDER BY created_at DESC
LIMIT 20;

-- name: DeleteBeneficiary :execrows
DELETE FROM beneficiaries
WHERE id = $1 AND user_id = $2;
