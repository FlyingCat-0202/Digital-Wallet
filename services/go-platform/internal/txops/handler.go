package txops

import (
	"encoding/json"
	"net/http"

	"nexus/go-platform/internal/pkg/internalauth"
)

// NewHandler creates the Day-0 walking skeleton HTTP handler for transaction-ops-service.
// Sprint 2 will attach Redis Streams Consumer Group, tx_read_db queries, WS ticket & Hub.
func NewHandler(internalToken string) http.Handler {
	mux := http.NewServeMux()

	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]any{
			"service": "transaction-ops-service",
			"status":  "UP",
		})
	})

	mux.HandleFunc("GET /api/v1/txops/ping", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]any{
			"service":    "transaction-ops-service",
			"status":     "UP",
			"request_id": internalauth.RequestID(r.Context()),
			"user_id":    internalauth.UserID(r.Context()),
		})
	})

	return internalauth.Middleware(internalToken, "/ws")(mux)
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}
