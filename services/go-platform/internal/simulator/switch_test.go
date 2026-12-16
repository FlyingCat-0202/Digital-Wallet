package simulator

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"nexus/go-platform/internal/pkg/hmacsign"
)

func TestNapasInquiryAndTimeoutReconciliation(t *testing.T) {
	sw := NewSwitch("sim-hmac-secret")
	h := sw.Handler()

	// 1. Account inquiry finds seeded VCB holder.
	inqReq := httptest.NewRequest(http.MethodPost, "/napas/v1/inquiry", bytes.NewBufferString(`{"bank_code":"vcb","account_number":"0071000888999"}`))
	inqRec := httptest.NewRecorder()
	h.ServeHTTP(inqRec, inqReq)
	if inqRec.Code != http.StatusOK {
		t.Fatalf("inquiry expected 200, got %d", inqRec.Code)
	}
	var inqResp map[string]any
	if err := json.NewDecoder(inqRec.Body).Decode(&inqResp); err != nil {
		t.Fatalf("decode inquiry: %v", err)
	}
	if inqResp["found"] != true || inqResp["account_holder_name"] != "TRAN VAN B" {
		t.Fatalf("unexpected inquiry resp: %+v", inqResp)
	}

	// 2. Switch fault mode to 504_TIMEOUT with final recon outcome SETTLED.
	modeReq := httptest.NewRequest(http.MethodPost, "/api/v1/simulator/fault-mode", bytes.NewBufferString(`{"mode":"504_TIMEOUT","recon_outcome":"SETTLED","delay_ms":0}`))
	modeRec := httptest.NewRecorder()
	h.ServeHTTP(modeRec, modeReq)
	if modeRec.Code != http.StatusOK {
		t.Fatalf("set fault mode expected 200, got %d", modeRec.Code)
	}

	// 3. Napas transfer returns 504, and idempotent retry returns same 504 without creating a second trace.
	txBody := `{"client_ref":"ord-timeout-1","bank_code":"VCB","account_number":"0071000888999","amount_vnd":12000000,"note":"Dat coc"}`
	for i := 0; i < 2; i++ {
		txReq := httptest.NewRequest(http.MethodPost, "/napas/v1/transfers", bytes.NewBufferString(txBody))
		txRec := httptest.NewRecorder()
		h.ServeHTTP(txRec, txReq)
		if txRec.Code != http.StatusGatewayTimeout {
			t.Fatalf("attempt %d expected 504, got %d", i+1, txRec.Code)
		}
	}

	// 4. Recon Worker queries by-ref and resolves final_status = SETTLED.
	reconReq := httptest.NewRequest(http.MethodGet, "/napas/v1/transfers/by-ref/ord-timeout-1", nil)
	reconRec := httptest.NewRecorder()
	h.ServeHTTP(reconRec, reconReq)
	if reconRec.Code != http.StatusOK {
		t.Fatalf("recon expected 200, got %d", reconRec.Code)
	}
	var reconResp map[string]any
	if err := json.NewDecoder(reconRec.Body).Decode(&reconResp); err != nil {
		t.Fatalf("decode recon: %v", err)
	}
	if reconResp["final_status"] != "SETTLED" || reconResp["napas_trace_id"] == "" {
		t.Fatalf("unexpected recon resp: %+v", reconResp)
	}

	// 5. Webhook signing helper produces verifiable HMAC headers.
	whBody := []byte(`{"event":"inbound"}`)
	whReq := httptest.NewRequest(http.MethodPost, "/webhooks/napas/inbound", bytes.NewReader(whBody))
	now := time.Now().UTC()
	sw.SignWebhook(whReq, whBody, now)
	err := hmacsign.Verify(
		"sim-hmac-secret",
		whReq.Header.Get(hmacsign.HeaderTimestamp),
		whReq.Header.Get(hmacsign.HeaderWebhookID),
		whReq.Header.Get(hmacsign.HeaderSignature),
		whBody,
		now,
		hmacsign.DefaultMaxSkew,
	)
	if err != nil {
		t.Fatalf("expected valid signed webhook, got %v", err)
	}
}
