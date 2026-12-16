package gateway

import (
	"io"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"nexus/go-platform/internal/pkg/internalauth"
	"nexus/go-platform/internal/pkg/jwtauth"
	"nexus/go-platform/internal/pkg/slogredact"
)

func TestGatewayStripsSpoofedHeadersAndInjectsVerifiedIdentity(t *testing.T) {
	var seenUserID, seenToken, seenReqID string
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenUserID = r.Header.Get(internalauth.HeaderUserID)
		seenToken = r.Header.Get(internalauth.HeaderInternalToken)
		seenReqID = r.Header.Get(internalauth.HeaderRequestID)
		w.WriteHeader(http.StatusOK)
	}))
	defer upstream.Close()

	cfg := Config{
		InternalToken:   "gateway-internal-secret",
		JWTSecret:       "jwt-signing-secret",
		IdentityURL:     upstream.URL,
		BankCoreURL:     upstream.URL,
		TxOpsURL:        upstream.URL,
		CopilotURL:      upstream.URL,
		SimulatorURL:    upstream.URL,
		RateLimitPerMin: 100,
	}
	handler, err := NewHandler(cfg, slogredact.NewLogger(io.Discard, "api-gateway"))
	if err != nil {
		t.Fatalf("NewHandler: %v", err)
	}

	// 1. Protected route without JWT must fail even if client spoofs x-user-id / x-internal-token.
	reqUnauth := httptest.NewRequest(http.MethodGet, "/api/v1/core/ping", nil)
	reqUnauth.Header.Set(internalauth.HeaderUserID, "spoofed-admin")
	reqUnauth.Header.Set(internalauth.HeaderInternalToken, "gateway-internal-secret")
	recUnauth := httptest.NewRecorder()
	handler.ServeHTTP(recUnauth, reqUnauth)
	if recUnauth.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401 without JWT, got %d", recUnauth.Code)
	}

	// 2. Public route must strip spoofed x-user-id before forwarding.
	reqPub := httptest.NewRequest(http.MethodPost, "/api/v1/auth/login", nil)
	reqPub.Header.Set(internalauth.HeaderUserID, "spoofed-user")
	recPub := httptest.NewRecorder()
	handler.ServeHTTP(recPub, reqPub)
	if recPub.Code != http.StatusOK {
		t.Fatalf("expected 200 on public login route, got %d", recPub.Code)
	}
	if seenUserID != "" {
		t.Fatalf("expected spoofed x-user-id stripped on public route, got %q", seenUserID)
	}
	if seenToken != "gateway-internal-secret" || seenReqID == "" {
		t.Fatalf("expected internal token and request id injected, got token=%q reqID=%q", seenToken, seenReqID)
	}

	// 3. Valid JWT sets x-user-id from token sub and overrides spoofed client header.
	signer := jwtauth.NewSigner("jwt-signing-secret")
	tok, err := signer.Sign(jwtauth.Claims{
		Sub: "real-user-uuid",
		IAT: time.Now().Unix(),
		EXP: time.Now().Add(10 * time.Minute).Unix(),
	})
	if err != nil {
		t.Fatalf("sign jwt: %v", err)
	}

	reqAuth := httptest.NewRequest(http.MethodGet, "/api/v1/core/ping", nil)
	reqAuth.Header.Set("Authorization", "Bearer "+tok)
	reqAuth.Header.Set(internalauth.HeaderUserID, "evil-user")
	recAuth := httptest.NewRecorder()
	handler.ServeHTTP(recAuth, reqAuth)
	if recAuth.Code != http.StatusOK {
		t.Fatalf("expected 200 with valid JWT, got %d", recAuth.Code)
	}
	if seenUserID != "real-user-uuid" {
		t.Fatalf("expected real-user-uuid from JWT, got %q", seenUserID)
	}
}
