package jwtauth

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"strings"
	"time"
)

var (
	ErrInvalidToken = errors.New("invalid jwt token")
	ErrExpiredToken = errors.New("jwt token expired")
)

type Claims struct {
	Sub   string `json:"sub"`
	Email string `json:"email,omitempty"`
	JTI   string `json:"jti,omitempty"`
	IAT   int64  `json:"iat"`
	EXP   int64  `json:"exp"`
}

type jwtHeader struct {
	Alg string `json:"alg"`
	Typ string `json:"typ"`
}

type Signer struct {
	secret []byte
	now    func() time.Time
}

func NewSigner(secret string) *Signer {
	return &Signer{
		secret: []byte(secret),
		now:    time.Now,
	}
}

func (s *Signer) Sign(claims Claims) (string, error) {
	if len(s.secret) == 0 || claims.Sub == "" {
		return "", ErrInvalidToken
	}
	headerBytes, err := json.Marshal(jwtHeader{Alg: "HS256", Typ: "JWT"})
	if err != nil {
		return "", err
	}
	payloadBytes, err := json.Marshal(claims)
	if err != nil {
		return "", err
	}

	enc := base64.RawURLEncoding
	signingInput := enc.EncodeToString(headerBytes) + "." + enc.EncodeToString(payloadBytes)
	sig := s.computeMAC(signingInput)
	return signingInput + "." + enc.EncodeToString(sig), nil
}

func (s *Signer) Verify(tokenStr string) (Claims, error) {
	var zero Claims
	if len(s.secret) == 0 {
		return zero, ErrInvalidToken
	}
	parts := strings.Split(tokenStr, ".")
	if len(parts) != 3 {
		return zero, ErrInvalidToken
	}

	enc := base64.RawURLEncoding
	headerBytes, err := enc.DecodeString(parts[0])
	if err != nil {
		return zero, ErrInvalidToken
	}
	var h jwtHeader
	if err := json.Unmarshal(headerBytes, &h); err != nil {
		return zero, ErrInvalidToken
	}
	// Reject alg=none or unexpected algorithms.
	if h.Alg != "HS256" || (h.Typ != "" && h.Typ != "JWT") {
		return zero, ErrInvalidToken
	}

	gotSig, err := enc.DecodeString(parts[2])
	if err != nil {
		return zero, ErrInvalidToken
	}
	wantSig := s.computeMAC(parts[0] + "." + parts[1])
	if !hmac.Equal(gotSig, wantSig) {
		return zero, ErrInvalidToken
	}

	payloadBytes, err := enc.DecodeString(parts[1])
	if err != nil {
		return zero, ErrInvalidToken
	}
	var claims Claims
	if err := json.Unmarshal(payloadBytes, &claims); err != nil {
		return zero, ErrInvalidToken
	}
	if claims.Sub == "" || claims.EXP <= 0 {
		return zero, ErrInvalidToken
	}
	if s.now().Unix() >= claims.EXP {
		return zero, ErrExpiredToken
	}
	return claims, nil
}

func (s *Signer) computeMAC(input string) []byte {
	mac := hmac.New(sha256.New, s.secret)
	_, _ = mac.Write([]byte(input))
	return mac.Sum(nil)
}
