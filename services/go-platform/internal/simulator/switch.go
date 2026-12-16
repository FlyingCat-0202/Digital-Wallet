package simulator

import (
	"encoding/json"
	"fmt"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"

	"nexus/go-platform/internal/pkg/apperror"
	"nexus/go-platform/internal/pkg/hmacsign"
	"nexus/go-platform/internal/pkg/internalauth"
)

const (
	FaultModeSuccess  = "200_SUCCESS"
	FaultModeRejected = "422_REJECTED"
	FaultModeTimeout  = "504_TIMEOUT"
)

type FaultConfig struct {
	Mode         string `json:"mode"`
	ReconOutcome string `json:"recon_outcome"` // SETTLED | REVERSED when Mode == 504_TIMEOUT
	DelayMS      int    `json:"delay_ms"`
}

type transferRecord struct {
	ClientRef     string
	NapasTraceID  string
	HTTPStatus    int
	HTTPBody      map[string]any
	FinalStatus   string // SETTLED | REVERSED (returned by /napas/v1/transfers/by-ref/{order_id})
	FailureReason string
}

type Switch struct {
	mu            sync.RWMutex
	fault         FaultConfig
	accounts      map[string]string // "BANK_CODE:ACCOUNT_NUMBER" -> holder name
	transfers     map[string]*transferRecord
	traceSeq      int64
	webhookSecret string
}

func NewSwitch(webhookSecret string) *Switch {
	return &Switch{
		fault: FaultConfig{
			Mode:         FaultModeSuccess,
			ReconOutcome: "SETTLED",
			DelayMS:      0,
		},
		accounts: map[string]string{
			"VCB:0071000888999": "TRAN VAN B",
			"TCB:1903666888999": "NGUYEN THI C",
			"MB:0988777666":     "LE VAN D",
		},
		transfers:     make(map[string]*transferRecord),
		webhookSecret: webhookSecret,
	}
}

func (s *Switch) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", s.handleHealth)
	mux.HandleFunc("GET /api/v1/simulator/ping", s.handlePing)
	mux.HandleFunc("GET /api/v1/simulator/fault-mode", s.handleGetFaultMode)
	mux.HandleFunc("POST /api/v1/simulator/fault-mode", s.handleSetFaultMode)
	mux.HandleFunc("POST /napas/v1/inquiry", s.handleNapasInquiry)
	mux.HandleFunc("POST /napas/v1/transfers", s.handleNapasTransfer)
	mux.HandleFunc("GET /napas/v1/transfers/by-ref/{order_id}", s.handleNapasReconQuery)
	return mux
}

// SignWebhook attaches HMAC-SHA256 anti-replay headers matching bank-core expectations.
func (s *Switch) SignWebhook(req *http.Request, body []byte, now time.Time) string {
	webhookID := internalauth.NewUUIDv4()
	sig := hmacsign.Sign(s.webhookSecret, now, webhookID, body)
	req.Header.Set(hmacsign.HeaderWebhookID, webhookID)
	req.Header.Set(hmacsign.HeaderTimestamp, strconv.FormatInt(now.Unix(), 10))
	req.Header.Set(hmacsign.HeaderSignature, sig)
	return webhookID
}

func (s *Switch) handleHealth(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"service": "external-simulator",
		"status":  "UP",
	})
}

func (s *Switch) handlePing(w http.ResponseWriter, r *http.Request) {
	reqID := strings.TrimSpace(r.Header.Get(internalauth.HeaderRequestID))
	if reqID == "" {
		reqID = internalauth.NewUUIDv4()
	}
	w.Header().Set(internalauth.HeaderRequestID, reqID)
	writeJSON(w, http.StatusOK, map[string]any{
		"service":    "external-simulator",
		"status":     "UP",
		"request_id": reqID,
	})
}

func (s *Switch) handleGetFaultMode(w http.ResponseWriter, r *http.Request) {
	s.mu.RLock()
	cfg := s.fault
	s.mu.RUnlock()
	writeJSON(w, http.StatusOK, cfg)
}

func (s *Switch) handleSetFaultMode(w http.ResponseWriter, r *http.Request) {
	var in FaultConfig
	if err := json.NewDecoder(r.Body).Decode(&in); err != nil {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "Invalid JSON payload", reqID(r))
		return
	}
	switch in.Mode {
	case FaultModeSuccess, FaultModeRejected, FaultModeTimeout:
	default:
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "mode must be 200_SUCCESS, 422_REJECTED, or 504_TIMEOUT", reqID(r))
		return
	}
	if in.ReconOutcome == "" {
		in.ReconOutcome = "SETTLED"
	}
	if in.ReconOutcome != "SETTLED" && in.ReconOutcome != "REVERSED" {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "recon_outcome must be SETTLED or REVERSED", reqID(r))
		return
	}
	if in.DelayMS < 0 || in.DelayMS > 30000 {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "delay_ms must be between 0 and 30000", reqID(r))
		return
	}

	s.mu.Lock()
	s.fault = in
	s.mu.Unlock()
	writeJSON(w, http.StatusOK, in)
}

func (s *Switch) handleNapasInquiry(w http.ResponseWriter, r *http.Request) {
	var req struct {
		BankCode      string `json:"bank_code"`
		AccountNumber string `json:"account_number"`
	}
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "Invalid JSON payload", reqID(r))
		return
	}
	bank := strings.ToUpper(strings.TrimSpace(req.BankCode))
	acc := strings.TrimSpace(req.AccountNumber)
	if bank == "" || acc == "" {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "bank_code and account_number are required", reqID(r))
		return
	}

	s.mu.RLock()
	holder, found := s.accounts[bank+":"+acc]
	s.mu.RUnlock()

	writeJSON(w, http.StatusOK, map[string]any{
		"found":               found,
		"bank_code":           bank,
		"account_number":      acc,
		"account_holder_name": holder,
	})
}

func (s *Switch) handleNapasTransfer(w http.ResponseWriter, r *http.Request) {
	var req struct {
		ClientRef     string `json:"client_ref"`
		BankCode      string `json:"bank_code"`
		AccountNumber string `json:"account_number"`
		AmountVND     int64  `json:"amount_vnd"`
		Note          string `json:"note"`
	}
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "Invalid JSON payload", reqID(r))
		return
	}
	req.ClientRef = strings.TrimSpace(req.ClientRef)
	req.BankCode = strings.ToUpper(strings.TrimSpace(req.BankCode))
	req.AccountNumber = strings.TrimSpace(req.AccountNumber)
	if req.ClientRef == "" || req.BankCode == "" || req.AccountNumber == "" || req.AmountVND <= 0 {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "client_ref, bank_code, account_number, and amount_vnd > 0 are required", reqID(r))
		return
	}

	s.mu.RLock()
	delay := time.Duration(s.fault.DelayMS) * time.Millisecond
	s.mu.RUnlock()
	if delay > 0 {
		select {
		case <-time.After(delay):
		case <-r.Context().Done():
			return
		}
	}

	s.mu.Lock()
	defer s.mu.Unlock()

	if existing, ok := s.transfers[req.ClientRef]; ok {
		writeJSON(w, existing.HTTPStatus, existing.HTTPBody)
		return
	}

	s.traceSeq++
	traceID := fmt.Sprintf("NPS_%06d", s.traceSeq)

	rec := &transferRecord{
		ClientRef:    req.ClientRef,
		NapasTraceID: traceID,
	}

	switch s.fault.Mode {
	case FaultModeRejected:
		rec.HTTPStatus = http.StatusUnprocessableEntity
		rec.FinalStatus = "REVERSED"
		rec.FailureReason = "RECIPIENT_ACCOUNT_FROZEN"
		rec.HTTPBody = map[string]any{
			"status":         "REJECTED",
			"napas_trace_id": traceID,
			"client_ref":     req.ClientRef,
			"failure_reason": rec.FailureReason,
		}
	case FaultModeTimeout:
		rec.HTTPStatus = http.StatusGatewayTimeout
		rec.FinalStatus = s.fault.ReconOutcome
		if rec.FinalStatus == "REVERSED" {
			rec.FailureReason = "BENEFICIARY_BANK_DECLINED"
		}
		rec.HTTPBody = map[string]any{
			"status":     "TIMEOUT",
			"client_ref": req.ClientRef,
			"message":    "Simulated Napas 504 timeout; query /napas/v1/transfers/by-ref/{order_id} to reconcile",
		}
	default:
		rec.HTTPStatus = http.StatusOK
		rec.FinalStatus = "SETTLED"
		rec.HTTPBody = map[string]any{
			"status":         "SETTLED",
			"napas_trace_id": traceID,
			"client_ref":     req.ClientRef,
		}
	}

	s.transfers[req.ClientRef] = rec
	writeJSON(w, rec.HTTPStatus, rec.HTTPBody)
}

func (s *Switch) handleNapasReconQuery(w http.ResponseWriter, r *http.Request) {
	orderID := strings.TrimSpace(r.PathValue("order_id"))
	if orderID == "" {
		apperror.WriteJSON(w, http.StatusBadRequest, apperror.CodeValidationError, "order_id is required", reqID(r))
		return
	}

	s.mu.RLock()
	rec, ok := s.transfers[orderID]
	s.mu.RUnlock()
	if !ok {
		apperror.WriteJSON(w, http.StatusNotFound, apperror.CodeNotFound, "Transfer reference not found", reqID(r))
		return
	}

	writeJSON(w, http.StatusOK, map[string]any{
		"client_ref":     rec.ClientRef,
		"napas_trace_id": rec.NapasTraceID,
		"final_status":   rec.FinalStatus,
		"failure_reason": rec.FailureReason,
	})
}

func reqID(r *http.Request) string {
	if id := strings.TrimSpace(r.Header.Get(internalauth.HeaderRequestID)); id != "" {
		return id
	}
	return internalauth.NewUUIDv4()
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}
