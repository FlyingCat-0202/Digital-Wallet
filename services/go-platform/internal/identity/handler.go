package identity

import (
	"encoding/json"
	"net/http"

	"nexus/go-platform/internal/pkg/internalauth"
)

// NewHandler creates the Day-0 walking skeleton HTTP handler for identity-service.
// Sprint 1 will wire PostgreSQL (sqlc), Redis PIN rate-limiting, and gRPC servers here.
func NewHandler(internalToken string) http.Handler {
	mux := http.NewServeMux()

	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]any{
			"service": "identity-service",
			"status":  "UP",
		})
	})

	mux.HandleFunc("GET /api/v1/identity/ping", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]any{
			"service":    "identity-service",
			"status":     "UP",
			"request_id": internalauth.RequestID(r.Context()),
			"user_id":    internalauth.UserID(r.Context()),
		})
	})

	return internalauth.Middleware(internalToken)(mux)
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}
