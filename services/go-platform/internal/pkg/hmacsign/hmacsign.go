package hmacsign

import (
	"crypto/hmac"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"errors"
	"fmt"
	"strconv"
	"time"
)

const (
	HeaderWebhookID = "X-Webhook-Id"
	HeaderTimestamp = "X-Timestamp"
	HeaderSignature = "X-Signature"
	DefaultMaxSkew  = 5 * time.Minute
)

var (
	ErrMissingHeaders   = errors.New("missing webhook signature headers")
	ErrTimestampExpired = errors.New("webhook timestamp outside allowed window")
	ErrInvalidSignature = errors.New("invalid webhook hmac signature")
)

// Sign computes lowercase hex HMAC-SHA256 over "{unix_ts}.{webhook_id}.{raw_body}".
func Sign(secret string, ts time.Time, webhookID string, body []byte) string {
	mac := hmac.New(sha256.New, []byte(secret))
	_, _ = fmt.Fprintf(mac, "%d.%s.", ts.Unix(), webhookID)
	_, _ = mac.Write(body)
	return hex.EncodeToString(mac.Sum(nil))
}

func Verify(secret, timestampHeader, webhookID, signatureHeader string, body []byte, now time.Time, maxSkew time.Duration) error {
	if secret == "" || timestampHeader == "" || webhookID == "" || signatureHeader == "" {
		return ErrMissingHeaders
	}
	tsUnix, err := strconv.ParseInt(timestampHeader, 10, 64)
	if err != nil {
		return ErrTimestampExpired
	}
	skew := now.Sub(time.Unix(tsUnix, 0))
	if skew < 0 {
		skew = -skew
	}
	if skew > maxSkew {
		return ErrTimestampExpired
	}

	expected := Sign(secret, time.Unix(tsUnix, 0), webhookID, body)
	if subtle.ConstantTimeCompare([]byte(expected), []byte(signatureHeader)) != 1 {
		return ErrInvalidSignature
	}
	return nil
}
