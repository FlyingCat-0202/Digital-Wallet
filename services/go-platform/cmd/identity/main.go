package main

import (
	"context"
	"os"
	"os/signal"
	"syscall"

	"nexus/go-platform/internal/identity"
	"nexus/go-platform/internal/pkg/config"
	"nexus/go-platform/internal/pkg/httpserver"
	"nexus/go-platform/internal/pkg/slogredact"
)

func main() {
	logger := slogredact.NewLogger(os.Stdout, "identity-service")

	internalToken := config.Get("INTERNAL_AUTH_TOKEN", "dev-internal-zero-trust-token-change-me")
	handler := identity.NewHandler(internalToken)

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	port := config.Get("IDENTITY_PORT", "8081")
	if err := httpserver.Run(ctx, logger, ":"+port, handler); err != nil {
		logger.Error("identity server stopped with error", "err", err)
		os.Exit(1)
	}
}
