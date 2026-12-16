package identity

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"nexus/go-platform/internal/pkg/internalauth"
)

func TestIdentityWalkingSkeletonPing(t *testing.T) {
	h := NewHandler("dev-token")

	req := httptest.NewRequest(http.MethodGet, "/api/v1/identity/ping", nil)
	req.Header.Set(internalauth.HeaderInternalToken, "dev-token")
	req.Header.Set(internalauth.HeaderRequestID, "req-id-1")
	req.Header.Set(internalauth.HeaderUserID, "user-1")
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d", rec.Code)
	}
	var out map[string]any
	if err := json.NewDecoder(rec.Body).Decode(&out); err != nil {
		t.Fatalf("decode: %v", err)
	}
	if out["service"] != "identity-service" || out["user_id"] != "user-1" || out["request_id"] != "req-id-1" {
		t.Fatalf("unexpected ping response: %+v", out)
	}
}
