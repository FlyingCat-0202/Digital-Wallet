package jwtauth

import (
	"errors"
	"testing"
	"time"
)

func TestSignAndVerify(t *testing.T) {
	fixedNow := time.Date(2026, 12, 16, 12, 0, 0, 0, time.UTC)
	signer := NewSigner("super-secret-jwt-key")
	signer.now = func() time.Time { return fixedNow }

	tok, err := signer.Sign(Claims{
		Sub:   "user-uuid-1",
		Email: "user@nexus.bank",
		IAT:   fixedNow.Unix(),
		EXP:   fixedNow.Add(15 * time.Minute).Unix(),
	})
	if err != nil {
		t.Fatalf("Sign failed: %v", err)
	}

	got, err := signer.Verify(tok)
	if err != nil {
		t.Fatalf("Verify failed: %v", err)
	}
	if got.Sub != "user-uuid-1" || got.Email != "user@nexus.bank" {
		t.Fatalf("unexpected claims: %+v", got)
	}

	// Tampered token must fail.
	if _, err := signer.Verify(tok + "x"); !errors.Is(err, ErrInvalidToken) {
		t.Fatalf("expected ErrInvalidToken for tampered token, got %v", err)
	}

	// Expired token must return ErrExpiredToken.
	signer.now = func() time.Time { return fixedNow.Add(16 * time.Minute) }
	if _, err := signer.Verify(tok); !errors.Is(err, ErrExpiredToken) {
		t.Fatalf("expected ErrExpiredToken, got %v", err)
	}
}
