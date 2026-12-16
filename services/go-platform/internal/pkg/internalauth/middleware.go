package internalauth

import (
	"context"
	"crypto/rand"
	"crypto/subtle"
	"fmt"
	"net/http"
	"strings"

	"nexus/go-platform/internal/pkg/apperror"
)

// Header names MUST stay identical to bank-core RequestContext.java.
const (
	HeaderRequestID     = "x-request-id"
	HeaderUserID        = "x-user-id"
	HeaderInternalToken = "x-internal-token"
)

type ctxKey string

const (
	ctxKeyRequestID ctxKey = "request_id"
	ctxKeyUserID    ctxKey = "user_id"
)

func WithRequestID(ctx context.Context, id string) context.Context {
	return context.WithValue(ctx, ctxKeyRequestID, id)
}

func RequestID(ctx context.Context) string {
	if v, ok := ctx.Value(ctxKeyRequestID).(string); ok {
		return v
	}
	return ""
}

func WithUserID(ctx context.Context, id string) context.Context {
	return context.WithValue(ctx, ctxKeyUserID, id)
}

func UserID(ctx context.Context) string {
	if v, ok := ctx.Value(ctxKeyUserID).(string); ok {
		return v
	}
	return ""
}

// NewUUIDv4 generates a random RFC 4122 UUIDv4 string without external deps.
func NewUUIDv4() string {
	var b [16]byte
	_, _ = rand.Read(b[:])
	b[6] = (b[6] & 0x0f) | 0x40
	b[8] = (b[8] & 0x3f) | 0x80
	return fmt.Sprintf("%08x-%04x-%04x-%04x-%012x",
		b[0:4], b[4:6], b[6:8], b[8:10], b[10:16])
}

// Middleware enforces x-internal-token on downstream REST endpoints and populates
// x-request-id and x-user-id into request context.
func Middleware(expectedToken string, skipPaths ...string) func(http.Handler) http.Handler {
	expectedBytes := []byte(expectedToken)
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			reqID := strings.TrimSpace(r.Header.Get(HeaderRequestID))
			if reqID == "" {
				reqID = NewUUIDv4()
			}
			w.Header().Set(HeaderRequestID, reqID)

			ctx := WithRequestID(r.Context(), reqID)
			if uid := strings.TrimSpace(r.Header.Get(HeaderUserID)); uid != "" {
				ctx = WithUserID(ctx, uid)
			}
			r = r.WithContext(ctx)

			if shouldSkip(r.URL.Path, skipPaths) {
				next.ServeHTTP(w, r)
				return
			}

			provided := r.Header.Get(HeaderInternalToken)
			if len(expectedBytes) == 0 || subtle.ConstantTimeCompare(expectedBytes, []byte(provided)) != 1 {
				apperror.WriteJSON(w, http.StatusUnauthorized, apperror.CodeUnauthorized, "Invalid or missing internal auth token", reqID)
				return
			}

			next.ServeHTTP(w, r)
		})
	}
}

func shouldSkip(path string, skipPaths []string) bool {
	if path == "/healthz" {
		return true
	}
	for _, pattern := range skipPaths {
		if strings.HasSuffix(pattern, "*") {
			if strings.HasPrefix(path, strings.TrimSuffix(pattern, "*")) {
				return true
			}
		} else if path == pattern {
			return true
		}
	}
	return false
}
