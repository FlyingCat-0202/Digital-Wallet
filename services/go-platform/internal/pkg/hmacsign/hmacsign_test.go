package hmacsign

import (
	"errors"
	"strconv"
	"testing"
	"time"
)

func TestSignAndVerifyWebhook(t *testing.T) {
	now := time.Date(2026, 12, 16, 12, 0, 0, 0, time.UTC)
	body := []byte(`{"amount_vnd":1500000}`)
	secret := "webhook-hmac-secret"
	wid := "wh-001"

	sig := Sign(secret, now, wid, body)
	tsStr := strconv.FormatInt(now.Unix(), 10)

	if err := Verify(secret, tsStr, wid, sig, body, now.Add(2*time.Minute), DefaultMaxSkew); err != nil {
		t.Fatalf("expected valid webhook signature, got %v", err)
	}

	// Replay outside 5-minute window must fail.
	if err := Verify(secret, tsStr, wid, sig, body, now.Add(6*time.Minute), DefaultMaxSkew); !errors.Is(err, ErrTimestampExpired) {
		t.Fatalf("expected ErrTimestampExpired, got %v", err)
	}

	// Tampered body must fail.
	if err := Verify(secret, tsStr, wid, sig, []byte(`{"amount_vnd":9999999}`), now, DefaultMaxSkew); !errors.Is(err, ErrInvalidSignature) {
		t.Fatalf("expected ErrInvalidSignature, got %v", err)
	}
}
