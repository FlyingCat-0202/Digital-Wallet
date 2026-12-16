package gateway

import (
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"strconv"
	"strings"
	"sync"
	"time"

	"nexus/go-platform/internal/pkg/apperror"
	"nexus/go-platform/internal/pkg/internalauth"
	"nexus/go-platform/internal/pkg/jwtauth"
)

type Config struct {
	InternalToken   string
	JWTSecret       string
	IdentityURL     string
	BankCoreURL     string
	TxOpsURL        string
	CopilotURL      string
	SimulatorURL    string
	RateLimitPerMin int
}

type route struct {
	prefix        string
	exact         bool
	requireJWT    bool
	injectToken   bool
	proxy         *httputil.ReverseProxy
}

type windowCounter struct {
	count   int
	resetAt time.Time
}

// shortcut: in-memory fixed-window limiter for Day-0; replace with Redis sliding-window Lua script in Sprint 1.
type rateLimiter struct {
	mu      sync.Mutex
	limit   int
	buckets map[string]*windowCounter
}

func newRateLimiter(limitPerMin int) *rateLimiter {
	return &rateLimiter{
		limit:   limitPerMin,
		buckets: make(map[string]*windowCounter),
	}
}

func (rl *rateLimiter) allow(key string, now time.Time) (bool, int) {
	if rl.limit <= 0 {
		return true, 0
	}
	rl.mu.Lock()
	defer rl.mu.Unlock()

	b, ok := rl.buckets[key]
	if !ok || now.After(b.resetAt) {
		rl.buckets[key] = &windowCounter{
			count:   1,
			resetAt: now.Add(time.Minute),
		}
		return true, 0
	}
	if b.count >= rl.limit {
		retryAfter := int(b.resetAt.Sub(now).Seconds())
		if retryAfter < 1 {
			retryAfter = 1
		}
		return false, retryAfter
	}
	b.count++
	return true, 0
}

func NewHandler(cfg Config, logger *slog.Logger) (http.Handler, error) {
	idProxy, err := buildProxy(cfg.IdentityURL, false, logger)
	if err != nil {
		return nil, fmt.Errorf("identity proxy: %w", err)
	}
	coreProxy, err := buildProxy(cfg.BankCoreURL, false, logger)
	if err != nil {
		return nil, fmt.Errorf("bank-core proxy: %w", err)
	}
	txProxy, err := buildProxy(cfg.TxOpsURL, false, logger)
	if err != nil {
		return nil, fmt.Errorf("txops proxy: %w", err)
	}
	copilotProxy, err := buildProxy(cfg.CopilotURL, true, logger)
	if err != nil {
		return nil, fmt.Errorf("copilot proxy: %w", err)
	}
	simProxy, err := buildProxy(cfg.SimulatorURL, false, logger)
	if err != nil {
		return nil, fmt.Errorf("simulator proxy: %w", err)
	}

	routes := []route{
		// Public auth endpoints (no JWT required)
		{prefix: "/api/v1/auth/register", exact: true, requireJWT: false, injectToken: true, proxy: idProxy},
		{prefix: "/api/v1/auth/login", exact: true, requireJWT: false, injectToken: true, proxy: idProxy},
		{prefix: "/api/v1/auth/refresh", exact: true, requireJWT: false, injectToken: true, proxy: idProxy},

		// Protected identity endpoints
		{prefix: "/api/v1/auth/", requireJWT: true, injectToken: true, proxy: idProxy},
		{prefix: "/api/v1/identity/", requireJWT: true, injectToken: true, proxy: idProxy},
		{prefix: "/api/v1/beneficiaries", requireJWT: true, injectToken: true, proxy: idProxy},

		// Bank core endpoints (JWT required) & HMAC webhooks (no JWT, verified by HMAC at Core)
		{prefix: "/api/v1/core/", requireJWT: true, injectToken: true, proxy: coreProxy},
		{prefix: "/api/v1/accounts", requireJWT: true, injectToken: true, proxy: coreProxy},
		{prefix: "/api/v1/transfers", requireJWT: true, injectToken: true, proxy: coreProxy},
		{prefix: "/api/v1/payments/", requireJWT: true, injectToken: true, proxy: coreProxy},
		{prefix: "/api/v1/cards", requireJWT: true, injectToken: true, proxy: coreProxy},
		{prefix: "/api/v1/savings", requireJWT: true, injectToken: true, proxy: coreProxy},
		{prefix: "/api/v1/admin/ledger/", requireJWT: true, injectToken: true, proxy: coreProxy},
		{prefix: "/webhooks/", requireJWT: false, injectToken: false, proxy: coreProxy},

		// Transaction Ops & WebSocket (WS uses one-time ?ticket= verified by txops)
		{prefix: "/api/v1/txops/", requireJWT: true, injectToken: true, proxy: txProxy},
		{prefix: "/api/v1/transactions", requireJWT: true, injectToken: true, proxy: txProxy},
		{prefix: "/api/v1/ws-ticket", exact: true, requireJWT: true, injectToken: true, proxy: txProxy},
		{prefix: "/ws", exact: true, requireJWT: false, injectToken: false, proxy: txProxy},

		// AI Copilot SSE streaming
		{prefix: "/api/copilot/", requireJWT: true, injectToken: true, proxy: copilotProxy},

		// External Simulator control plane (dev/demo)
		{prefix: "/api/v1/simulator/", requireJWT: false, injectToken: false, proxy: simProxy},
	}

	signer := jwtauth.NewSigner(cfg.JWTSecret)
	limiter := newRateLimiter(cfg.RateLimitPerMin)

	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		reqID := strings.TrimSpace(r.Header.Get(internalauth.HeaderRequestID))
		if reqID == "" {
			reqID = internalauth.NewUUIDv4()
		}
		w.Header().Set(internalauth.HeaderRequestID, reqID)

		// Security boundary: strip spoofable internal headers sent by external clients.
		r.Header.Del(internalauth.HeaderUserID)
		r.Header.Del(internalauth.HeaderInternalToken)

		if r.URL.Path == "/healthz" {
			writeJSON(w, http.StatusOK, map[string]any{
				"service": "api-gateway",
				"status":  "UP",
			})
			return
		}
		if r.URL.Path == "/api/v1/gateway/ping" {
			writeJSON(w, http.StatusOK, map[string]any{
				"service":    "api-gateway",
				"status":     "UP",
				"request_id": reqID,
				"user_id":    "",
			})
			return
		}

		matched, ok := matchRoute(routes, r.URL.Path)
		if !ok {
			apperror.WriteJSON(w, http.StatusNotFound, apperror.CodeNotFound, "Route not found", reqID)
			return
		}

		userID := ""
		if matched.requireJWT {
			claims, err := authenticateBearer(signer, r.Header.Get("Authorization"))
			if err != nil {
				code := apperror.CodeUnauthorized
				if errors.Is(err, jwtauth.ErrExpiredToken) {
					code = apperror.CodeTokenExpired
				}
				apperror.WriteJSON(w, http.StatusUnauthorized, code, "Invalid or expired bearer token", reqID)
				return
			}
			userID = claims.Sub
		}

		rlKey := "ip:" + clientIP(r)
		if userID != "" {
			rlKey = "usr:" + userID
		}
		if allowed, retryAfter := limiter.allow(rlKey, time.Now()); !allowed {
			w.Header().Set("Retry-After", strconv.Itoa(retryAfter))
			apperror.WriteJSON(w, http.StatusTooManyRequests, apperror.CodeRateLimitExceeded, "Too many requests", reqID)
			return
		}

		r.Header.Set(internalauth.HeaderRequestID, reqID)
		if userID != "" {
			r.Header.Set(internalauth.HeaderUserID, userID)
		}
		if matched.injectToken {
			r.Header.Set(internalauth.HeaderInternalToken, cfg.InternalToken)
		}

		matched.proxy.ServeHTTP(w, r)
	}), nil
}

func buildProxy(rawURL string, streamFlush bool, logger *slog.Logger) (*httputil.ReverseProxy, error) {
	u, err := url.Parse(rawURL)
	if err != nil || u.Scheme == "" || u.Host == "" {
		return nil, fmt.Errorf("invalid upstream url %q", rawURL)
	}
	p := &httputil.ReverseProxy{
		Rewrite: func(pr *httputil.ProxyRequest) {
			pr.SetURL(u)
			pr.SetXForwarded()
		},
		ErrorHandler: func(w http.ResponseWriter, r *http.Request, err error) {
			reqID := r.Header.Get(internalauth.HeaderRequestID)
			logger.Error("upstream proxy error", "upstream", u.Host, "path", r.URL.Path, "request_id", reqID, "err", err)
			apperror.WriteJSON(w, http.StatusBadGateway, apperror.CodeInternalError, "Upstream service unavailable", reqID)
		},
	}
	if streamFlush {
		// Flush SSE tokens immediately without buffering.
		p.FlushInterval = -1
	}
	return p, nil
}

func matchRoute(routes []route, path string) (route, bool) {
	for _, rt := range routes {
		if rt.exact {
			if path == rt.prefix {
				return rt, true
			}
			continue
		}
		if strings.HasPrefix(path, rt.prefix) {
			return rt, true
		}
	}
	return route{}, false
}

func authenticateBearer(signer *jwtauth.Signer, authHeader string) (jwtauth.Claims, error) {
	const prefix = "Bearer "
	if !strings.HasPrefix(authHeader, prefix) {
		return jwtauth.Claims{}, jwtauth.ErrInvalidToken
	}
	token := strings.TrimSpace(strings.TrimPrefix(authHeader, prefix))
	return signer.Verify(token)
}

func clientIP(r *http.Request) string {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}
