package main

import (
	"context"
	"os"
	"os/signal"
	"syscall"

	"nexus/go-platform/internal/gateway"
	"nexus/go-platform/internal/pkg/config"
	"nexus/go-platform/internal/pkg/httpserver"
	"nexus/go-platform/internal/pkg/slogredact"
)

func main() {
	logger := slogredact.NewLogger(os.Stdout, "api-gateway")

	cfg := gateway.Config{
		InternalToken:   config.Get("INTERNAL_AUTH_TOKEN", "dev-internal-zero-trust-token-change-me"),
		JWTSecret:       config.Get("JWT_SECRET", "dev-jwt-secret-change-me"),
		IdentityURL:     config.Get("IDENTITY_URL", "http://localhost:8081"),
		BankCoreURL:     config.Get("BANK_CORE_URL", "http://localhost:8082"),
		TxOpsURL:        config.Get("TXOPS_URL", "http://localhost:8083"),
		CopilotURL:      config.Get("COPILOT_URL", "http://localhost:8084"),
		SimulatorURL:    config.Get("SIMULATOR_URL", "http://localhost:8090"),
		RateLimitPerMin: config.GetInt("GATEWAY_RATE_LIMIT_PER_MIN", 120),
	}

	handler, err := gateway.NewHandler(cfg, logger)
	if err != nil {
		logger.Error("failed to initialize gateway router", "err", err)
		os.Exit(1)
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	port := config.Get("GATEWAY_PORT", "8080")
	if err := httpserver.Run(ctx, logger, ":"+port, handler); err != nil {
		logger.Error("gateway server stopped with error", "err", err)
		os.Exit(1)
	}
}
