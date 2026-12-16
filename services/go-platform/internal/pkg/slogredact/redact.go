package slogredact

import (
	"io"
	"log/slog"
	"strings"
)

var safeAllowlist = map[string]bool{
	"masked_pan":         true,
	"has_pin":            true,
	"remaining_attempts": true,
	"pin_locked":         true,
}

var sensitiveKeywords = []string{
	"password",
	"pin",
	"token",
	"secret",
	"authorization",
	"cookie",
	"cvv",
	"pan",
}

// NewLogger returns a JSON slog.Logger that redacts secrets, PINs, JWTs, and PANs.
func NewLogger(w io.Writer, service string) *slog.Logger {
	h := slog.NewJSONHandler(w, &slog.HandlerOptions{
		Level: slog.LevelInfo,
		ReplaceAttr: func(_ []string, a slog.Attr) slog.Attr {
			if isSensitiveKey(a.Key) {
				return slog.String(a.Key, "[REDACTED]")
			}
			return a
		},
	})
	return slog.New(h).With("service", service)
}

func isSensitiveKey(key string) bool {
	k := strings.ToLower(strings.TrimSpace(key))
	if safeAllowlist[k] {
		return false
	}
	for _, kw := range sensitiveKeywords {
		if strings.Contains(k, kw) {
			return true
		}
	}
	return false
}
