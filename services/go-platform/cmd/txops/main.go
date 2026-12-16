package main

import (
	"context"
	"os"
	"os/signal"
	"syscall"

	"nexus/go-platform/internal/pkg/config"
	"nexus/go-platform/internal/pkg/httpserver"
	"nexus/go-platform/internal/pkg/slogredact"
	"nexus/go-platform/internal/txops"
)

func main() {
	logger := slogredact.NewLogger(os.Stdout, "transaction-ops-service")

	internalToken := config.Get("INTERNAL_AUTH_TOKEN", "dev-internal-zero-trust-token-change-me")
	handler := txops.NewHandler(internalToken)

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	port := config.Get("TXOPS_PORT", "8083")
	if err := httpserver.Run(ctx, logger, ":"+port, handler); err != nil {
		logger.Error("txops server stopped with error", "err", err)
		os.Exit(1)
	}
}
