package main

import (
	"context"
	"os"
	"os/signal"
	"syscall"

	"nexus/go-platform/internal/pkg/config"
	"nexus/go-platform/internal/pkg/httpserver"
	"nexus/go-platform/internal/pkg/slogredact"
	"nexus/go-platform/internal/simulator"
)

func main() {
	logger := slogredact.NewLogger(os.Stdout, "external-simulator")

	webhookSecret := config.Get("WEBHOOK_HMAC_SECRET", "dev-webhook-hmac-secret-change-me")
	sw := simulator.NewSwitch(webhookSecret)

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	port := config.Get("SIMULATOR_PORT", "8090")
	if err := httpserver.Run(ctx, logger, ":"+port, sw.Handler()); err != nil {
		logger.Error("simulator server stopped with error", "err", err)
		os.Exit(1)
	}
}
