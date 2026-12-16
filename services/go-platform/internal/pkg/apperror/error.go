package apperror

import (
	"encoding/json"
	"net/http"
)

const (
	CodeUnauthorized        = "UNAUTHORIZED"
	CodeValidationError     = "VALIDATION_ERROR"
	CodeRateLimitExceeded   = "RATE_LIMIT_EXCEEDED"
	CodePinInvalid          = "PIN_INVALID"
	CodePinLocked           = "PIN_LOCKED"
	CodePinNotSet           = "PIN_NOT_SET"
	CodeEmailAlreadyExists  = "EMAIL_ALREADY_EXISTS"
	CodePhoneAlreadyExists  = "PHONE_ALREADY_EXISTS"
	CodeInvalidCredentials  = "INVALID_CREDENTIALS"
	CodeTokenExpired        = "TOKEN_EXPIRED"
	CodeTokenRevoked        = "TOKEN_REVOKED"
	CodeBeneficiaryNotFound = "BENEFICIARY_NOT_FOUND"
	CodeWsTicketInvalid     = "WS_TICKET_INVALID"
	CodeNotFound            = "NOT_FOUND"
	CodeInternalError       = "INTERNAL_ERROR"
)

// Body matches bank-core GlobalExceptionHandler and InternalAuthFilter JSON format.
type Body struct {
	ErrorCode string `json:"error_code"`
	Message   string `json:"message"`
	RequestID string `json:"request_id"`
}

func WriteJSON(w http.ResponseWriter, status int, code, message, requestID string) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(Body{
		ErrorCode: code,
		Message:   message,
		RequestID: requestID,
	})
}
