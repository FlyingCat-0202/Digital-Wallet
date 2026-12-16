# `services/go-platform` (Member 2 — Platform & Event Services)

Single Go 1.23 module compiling 4 lightweight binaries (`cmd/{gateway,identity,txops,simulator}`):

| Binary | Default Port | Role |
| :--- | :--- | :--- |
| `cmd/gateway` | `:8080` | Edge reverse proxy, JWT verification, header anti-spoofing, rate limiting |
| `cmd/identity` | `:8081` | IAM, JWT refresh rotation, Argon2id Step-up PIN, CIF & Beneficiaries |
| `cmd/txops` | `:8083` | CQRS Redis Streams consumer, rule categorizer, statement, WS ticket & hub |
| `cmd/simulator` | `:8090` | Napas 24/7 (`200/422/504` + Recon `by-ref`) & Visa POS HMAC webhook simulator |

## Local Commands

```bash
# Run tests & vet
cd services/go-platform
go vet ./...
go test -race ./...

# Run individual binaries
go run ./cmd/gateway
go run ./cmd/identity
go run ./cmd/txops
go run ./cmd/simulator

# Generate gRPC Go stubs (from repo root, requires buf CLI)
buf generate

# Generate sqlc repositories (from services/go-platform, requires sqlc CLI)
sqlc generate
```

See [docs/srs-member2-go-platform.md](../../docs/srs-member2-go-platform.md) for the complete functional & non-functional specification.
