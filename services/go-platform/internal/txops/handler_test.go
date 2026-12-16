package txops

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"nexus/go-platform/internal/pkg/internalauth"
)

func TestTxOpsWalkingSkeletonPing(t *testing.T) {
	h := NewHandler("dev-token")

	req := httptest.NewRequest(http.MethodGet, "/api/v1/txops/ping", nil)
	req.Header.Set(internalauth.HeaderInternalToken, "dev-token")
	req.Header.Set(internalauth.HeaderRequestID, "req-tx-1")
	req.Header.Set(internalauth.HeaderUserID, "user-9")
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d", rec.Code)
	}
	var out map[string]any
	if err := json.NewDecoder(rec.Body).Decode(&out); err != nil {
		t.Fatalf("decode: %v", err)
	}
	if out["service"] != "transaction-ops-service" || out["user_id"] != "user-9" {
		t.Fatalf("unexpected ping response: %+v", out)
	}
}
