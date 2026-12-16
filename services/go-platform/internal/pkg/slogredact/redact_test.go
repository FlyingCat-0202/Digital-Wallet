package slogredact

import (
	"bytes"
	"encoding/json"
	"testing"
)

func TestLoggerRedactsSensitiveFields(t *testing.T) {
	var buf bytes.Buffer
	logger := NewLogger(&buf, "identity-service")

	logger.Info("auth check",
		"raw_pin", "123456",
		"password", "hunter2",
		"x-internal-token", "top-secret",
		"masked_pan", "4111-XXXX-XXXX-4829",
		"has_pin", true,
		"user_id", "usr-1",
	)

	var out map[string]any
	if err := json.Unmarshal(buf.Bytes(), &out); err != nil {
		t.Fatalf("unmarshal log json: %v", err)
	}

	for _, secretKey := range []string{"raw_pin", "password", "x-internal-token"} {
		if out[secretKey] != "[REDACTED]" {
			t.Fatalf("expected %s to be redacted, got %v", secretKey, out[secretKey])
		}
	}
	if out["masked_pan"] != "4111-XXXX-XXXX-4829" {
		t.Fatalf("expected masked_pan preserved, got %v", out["masked_pan"])
	}
	if out["has_pin"] != true {
		t.Fatalf("expected has_pin preserved, got %v", out["has_pin"])
	}
}
