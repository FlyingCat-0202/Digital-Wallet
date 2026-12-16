package internalauth

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"nexus/go-platform/internal/pkg/apperror"
)

func TestMiddlewareRejectsMissingOrWrongToken(t *testing.T) {
	mw := Middleware("secret-token")
	h := mw(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
	}))

	req := httptest.NewRequest(http.MethodGet, "/api/v1/identity/ping", nil)
	req.Header.Set(HeaderRequestID, "req-123")
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)

	if rec.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401, got %d", rec.Code)
	}

	var body apperror.Body
	if err := json.NewDecoder(rec.Body).Decode(&body); err != nil {
		t.Fatalf("decode error body: %v", err)
	}
	if body.ErrorCode != apperror.CodeUnauthorized || body.RequestID != "req-123" {
		t.Fatalf("unexpected error body: %+v", body)
	}
}

func TestMiddlewareAllowsValidTokenAndPropagatesContext(t *testing.T) {
	mw := Middleware("secret-token")
	var gotReqID, gotUserID string
	h := mw(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotReqID = RequestID(r.Context())
		gotUserID = UserID(r.Context())
		w.WriteHeader(http.StatusOK)
	}))

	req := httptest.NewRequest(http.MethodGet, "/api/v1/identity/ping", nil)
	req.Header.Set(HeaderInternalToken, "secret-token")
	req.Header.Set(HeaderUserID, "usr-42")
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)

	if rec.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d", rec.Code)
	}
	if gotReqID == "" || gotUserID != "usr-42" {
		t.Fatalf("expected generated reqID and userID=usr-42, got reqID=%q userID=%q", gotReqID, gotUserID)
	}
}

func TestMiddlewareSkipsHealthzAndPatterns(t *testing.T) {
	mw := Middleware("secret-token", "/ws", "/webhooks/*")
	h := mw(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
	}))

	for _, path := range []string{"/healthz", "/ws", "/webhooks/napas/inbound"} {
		req := httptest.NewRequest(http.MethodGet, path, nil)
		rec := httptest.NewRecorder()
		h.ServeHTTP(rec, req)
		if rec.Code != http.StatusOK {
			t.Fatalf("expected %s to bypass auth, got %d", path, rec.Code)
		}
	}
}
