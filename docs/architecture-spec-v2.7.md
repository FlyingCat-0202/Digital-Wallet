> **Ghi chú đồng bộ Repo (Day-0):** `contracts/proto/banking/v2/internal.proto` và `services/bank-core` trên nhánh `main` hiện đang khóa ở phiên bản **v2.6** (chưa mở rộng RPC Sổ tiết kiệm). PR này giữ nguyên `internal.proto` v2.6 để không làm gãy build của `bank-core`; phần Sổ tiết kiệm v2.7 sẽ được nâng cấp đồng bộ ở Sprint 3.

# TÀI LIỆU ĐẶC TẢ KIẾN TRÚC HỆ THỐNG NGÂN HÀNG SỐ & AI BANKING COPILOT
**Phiên bản:** 2.7 (Full Digital Bank Edition — Day-0 Ready Blueprint)  
**Định vị sản phẩm:** Simulated Digital Bank (Core Banking Sandbox) — sở hữu Sổ cái Tổng (General Ledger), tài khoản thanh toán **CASA**, chuyển mạch liên ngân hàng **Napas 24/7**, phát hành **Thẻ ảo Visa (2 pha)**, huy động **Tiền gửi Tiết kiệm có kỳ hạn sinh lãi**, và **Zero-Trust AI Banking Copilot**.  
**Kiến trúc:** Polyglot Microservices (Java 21 + Go 1.23 + Python 3.12) • Multi-Schema ACID Core • 16-Shard Clearing/P&L • Two-Phase Settlement • Event-Driven CQRS • Angular 19 + Ionic 8 PWA  

---

## MỤC LỤC
1. [Bản sắc Ngân hàng số (vs. Ví điện tử) & Biên giới Phạm vi v1](#1-bản-sắc-ngân-hàng-số-vs-ví-điện-tử--biên-giới-phạm-vi-v1)
2. [Tech Stack & Chiến lược Frontend Đa nền tảng](#2-tech-stack--chiến-lược-frontend-đa-nền-tảng)
3. [Quy trình Khởi tạo Day-0 (Contract-First Workflow)](#3-quy-trình-khởi-tạo-day-0-contract-first-workflow)
4. [Nguyên lý Thiết kế Cốt lõi](#4-nguyên-lý-thiết-kế-cốt-lõi)
5. [Sơ đồ Kiến trúc Tổng thể (System Topology)](#5-sơ-đồ-kiến-trúc-tổng-thể-system-topology)
6. [Kiến trúc Nội bộ, Design Patterns & Cấu trúc Monorepo](#6-kiến-trúc-nội-bộ-design-patterns--cấu-trúc-monorepo)
7. [Đặc tả Microservices & Bảo mật Giao tiếp Nội bộ](#7-đặc-tả-microservices--bảo-mật-giao-tiếp-nội-bộ)
8. [Thiết kế Cơ sở Dữ liệu (DDL)](#8-thiết-kế-cơ-sở-dữ-liệu-ddl)
9. [Cơ chế Hạch toán: Nội bộ, Napas 24/7, Thẻ Visa POS & Sổ Tiết kiệm](#9-cơ-chế-hạch-toán-nội-bộ-napas-247-thẻ-visa-pos--sổ-tiết-kiệm)
10. [Hợp đồng Giao tiếp: gRPC (`.proto`) & Event Schema](#10-hợp-đồng-giao-tiếp-grpc-proto--event-schema)
11. [Kiến trúc AI Banking Copilot & Bảo mật Zero-Trust](#11-kiến-trúc-ai-banking-copilot--bảo-mật-zero-trust)
12. [Luồng Nghiệp vụ End-to-End (Mermaid Sequence)](#12-luồng-nghiệp-vụ-end-to-end-mermaid-sequence)
13. [Ma trận Chịu lỗi, Phân công Nhân sự & Lộ trình 4 Sprints](#13-ma-trận-chịu-lỗi-phân-công-nhân-sự--lộ-trình-4-sprints)

---

## 1. Bản sắc Ngân hàng số (vs. Ví điện tử) & Biên giới Phạm vi v1

Khác với ví điện tử (trung gian thanh toán giữ tiền 1:1 trong tài khoản đảm bảo, lãi suất 0%), hệ thống mô phỏng đúng **4 trụ cột cốt lõi của một Ngân hàng số**:

1. **Sổ cái Tổng (General Ledger & Live Trial Balance):** Quản lý trực tiếp các nhóm tài khoản kế toán ngân hàng trong cùng 1 hệ sổ cái cân bằng bằng `0`:
   * **Nợ phải trả khách hàng (Customer Liabilities):** `CASA` (tiền gửi thanh toán) & `SAVING` (mỗi sổ tiết kiệm là 1 tài khoản tiền gửi có kỳ hạn độc lập).
   * **Bù trừ thanh toán (Settlement Clearing):** `SYSTEM_NAPAS_CLEARING` & `SYSTEM_CARD_CLEARING` (mỗi loại 16 shards).
   * **Doanh thu & Chi phí Ngân hàng (P&L):** `SYSTEM_FEE_REVENUE` (thu phí chuyển khoản liên ngân hàng) & `SYSTEM_INTEREST_EXPENSE` (chi phí trả lãi tiền gửi tiết kiệm) — mỗi loại 16 shards.
   * **Nguồn vốn khởi tạo:** `SYSTEM_TREASURY`.
2. **Thanh toán Liên ngân hàng trực tiếp (Napas 24/7 hai chiều):** Hạch toán 2 pha với `ledger.holds`, tự đối soát `504 Timeout` và bút toán phí 3 chân.
3. **Phát hành Thẻ ảo Visa (Card Issuing 2 pha):** Đúng chuẩn mạng lưới thẻ `Authorization Hold → Capture / Void / Expiry` trừ trực tiếp vào CASA.
4. **Huy động Tiền gửi Tiết kiệm có kỳ hạn (Term Deposit):** Mở sổ từ CASA, tính lãi theo chuẩn `Actual/365` bằng số nguyên tuyệt đối (đúng hạn `4.5%–6.2%/năm` vs. tất toán trước hạn `0.10%/năm`), tất toán bằng **bút toán 3 chân** ghi nhận chi phí lãi từ `SYSTEM_INTEREST_EXPENSE` và hỗ trợ **Simulate Maturity (Tua ngày đáo hạn)** trên môi trường dev/demo.

| Trong phạm vi v1 (Chốt cứng) | Đẩy sang Phase 2 (Chủ động cắt để giữ đúng 8 tuần) |
| :--- | :--- |
| CASA, Chuyển nội bộ 1 pha, Napas 24/7 2 pha (đi/đến + phí), Thẻ ảo Visa 2 pha (Auth/Capture/Void/Lock), Sổ tiết kiệm (Mở sổ + Tất toán đúng hạn/trước hạn + Tua ngày đáo hạn), Bảng Cân đối Sổ cái Tổng (`Trial Balance`), AI Copilot HITL, PWA. | Dự chi lãi hàng đêm (*Daily Interest Accrual*), Tự động tái tục (*Auto-Rollover*), Tín dụng/Cho vay/Thấu chi/CIC, Tài khoản thu hộ VA, OAuth2, Build iOS `.ipa`, Camera QR. *(Capacitor Android `.apk` chỉ là Stretch Goal Sprint 4).* |

---

## 2. Tech Stack & Chiến lược Frontend Đa nền tảng

> **Điều kiện tiền đề của Polyglot Stack:** Kiến trúc dùng 1 JVM duy nhất (Java 21 cho Core) + 4 binary Go siêu nhẹ (~2–2.5 GB RAM cả stack Docker), **với điều kiện Member 1 đã quen Java/Spring và Member 2 đã quen Go**. Nếu một trong hai phải học mới từ đầu, cần thống nhất về 1 ngôn ngữ trước Day-0.

### 2.1. Bảng Công nghệ Chốt Cứng Toàn Hệ thống

| Thành phần | Công nghệ Chốt | Thư viện & Cấu hình Trọng tâm |
| :--- | :--- | :--- |
| **`bank-core-service`** | Java 21 + Spring Boot 3.3 | Virtual Threads (`enabled=true`, executor riêng cho gRPC), `JdbcClient`, `TransactionTemplate`, `BigInteger` (tính lãi chính xác), Flyway, `grpc-spring-boot-starter`, HikariCP. |
| **`api-gateway`** | Go 1.23 | `net/http/httputil` (Reverse Proxy + WS Upgrade), `golang-jwt/jwt/v5`, Redis Sliding-Window Rate Limiter. |
| **`identity-service`** | Go 1.23 | `chi`, `pgx/v5`, `sqlc`, `x/crypto/argon2`, `grpc-go`, `go-redis/v9`. |
| **`transaction-ops-service`** | Go 1.23 | `chi`, `pgx/v5`, `sqlc`, `coder/websocket` (hoặc `gorilla/websocket`), `grpc-go`, Redis Streams Consumer Group. |
| **`external-simulator`** | Go 1.23 | Giả lập cổng Napas 24/7 & Máy POS Visa (HMAC-SHA256 + Timestamp Webhook & Fault Injection `200 / 422 / 504`). |
| **`agent-copilot-service`** | Python 3.12 + FastAPI | LangGraph, `langgraph-checkpoint-postgres`, `grpcio`, Pydantic, SSE Streaming. |
| **`web-mobile-app`** | Angular 19 + Ionic 8 | Standalone Components, Angular Signals, RxJS, TailwindCSS, `@microsoft/fetch-event-source` (SSE), `@angular/pwa`. *(Capacitor Android `.apk` là Stretch Goal Sprint 4).* |
| **Data & Messaging** | PostgreSQL 16 & Redis 7 | 1 PostgreSQL Server quản lý 4 Logical DBs (`identity_db`, `bank_core_db`, `tx_read_db`, `copilot_memory_db`); Redis 7 cho PIN Rate-Limit, WS Tickets, Streams & Pub/Sub. |
| **Build & Codegen** | Buf CLI & Docker Compose | `buf.gen.yaml` sinh mã gRPC đồng bộ cho Java, Go và Python từ 1 file `.proto`. |

### 2.2. Kiến trúc Frontend (Angular 19 + Ionic 8 + PWA)

* **Angular 19 Standalone & Signals:** Loại bỏ `NgModule`; `AccountStore` dùng `signal()` và `computed()` cập nhật tức thời `availableBalance = computed(() => ledgerBalance() - heldBalance())` và `totalNetWorth = computed(() => ledgerBalance() + totalSavingBalance())` ngay khi WebSocket báo biến động.
* **Ionic Adaptive UI + TailwindCSS:** Mobile Web/PWA dùng `<ion-tabs>` và `<ion-modal [breakpoints]="[0, 0.75, 0.95]">` dạng Bottom Sheet cho Trusted Approval Sheet & PinPad; Desktop Web dùng `<ion-split-pane>` 3 cột (Navigation • Banking Dashboard • AI Copilot).
* **Functional Interceptors & `Idempotency-Key` theo phiên thao tác:**
  * `correlationIdInterceptor` → `jwtAuthInterceptor` (tự refresh token khi 401) → `idempotencyInterceptor`.
  * **Quy tắc cứng:** `Idempotency-Key` (UUIDv4) được tạo **1 lần khi user mở màn hình xác nhận / Approval Sheet** (giữ cố định suốt các lần bấm đúp hoặc retry mạng, chỉ sinh mới khi user đổi dữ liệu giao dịch). `idempotencyInterceptor` chỉ đọc key từ Angular `HttpContext` (`IDEMPOTENCY_KEY_TOKEN`), tuyệt đối không tự sinh UUID mới mỗi lần `http.post()`.

---

## 3. Quy trình Khởi tạo Day-0 (Contract-First Workflow)

1. **Quy ước Toàn cục:**
   * **Tiền tệ & Thời gian:** Tiền là số nguyên `int64` / `long` / `BIGINT` (VNĐ); tính lãi tiết kiệm dùng số học số nguyên lớn (`BigInteger`) làm tròn xuống đồng. Thời gian lưu UTC (`TIMESTAMPTZ`); ngày hạn mức và ngày đáo hạn sổ tiết kiệm tính theo `Asia/Ho_Chi_Minh`.
   * **Headers bắt buộc:** `x-request-id` (UUIDv4), `x-user-id` (từ JWT verified), và `x-internal-token` (kiểm tra trên **cả REST nội bộ lẫn gRPC**).
   * **Canonical Error Codes:** `INSUFFICIENT_FUNDS`, `DAILY_LIMIT_EXCEEDED`, `PIN_INVALID`, `PIN_LOCKED`, `CARD_LOCKED`, `SAVING_ALREADY_SETTLED`, `IDEMPOTENCY_CONFLICT`, `IDEMPOTENCY_PAYLOAD_MISMATCH`, `ACTION_EXPIRED`, `UNAUTHORIZED`.
2. **Khóa Hợp đồng (`contracts/`):** Chốt `internal.proto`, JSON Schema sự kiện và OpenAPI Gateway; chạy `make proto` sinh Stubs Java/Go/Python.
3. **Hạ tầng Local 1-Lệnh (`make infra-up && make migrate`):** Dựng PostgreSQL 16 (4 DBs) + Redis 7, chạy migrations, seed `SYSTEM_TREASURY` và 4 nhóm × 16 tài khoản shards (`NAPAS`, `CARD`, `FEE`, `INTEREST_EXPENSE`).
4. **Walking Skeleton:** Đi thông `Angular → Go Gateway → Python Copilot → Java Core → Redis Streams → Go TxOps → WebSocket Angular` in cùng `x-request-id` (và kiểm chứng Virtual Threads executor trên gRPC Server Java).
5. **4 Lát cắt Dọc (Vertical Slices):**
   * **Slice 1:** Auth JWT + `ProvisionUserAccount` + PIN + Cấp vốn `SYSTEM_TREASURY` + Chuyển nội bộ 1 pha + Outbox/WS.
   * **Slice 2:** Napas 24/7 2 pha (kèm phí 3 chân + Recon Worker `504`).
   * **Slice 3:** Thẻ ảo Visa POS 2 pha + **Sổ tiết kiệm có kỳ hạn (Mở sổ + Tất toán 3 chân + Simulate Maturity)** + Bảng cân đối Sổ cái Tổng (`Trial Balance`).
   * **Slice 4:** AI Banking Copilot đa bước + Trusted Approval Sheet + `k6` Concurrency Audit + PWA.

---

## 4. Nguyên lý Thiết kế Cốt lõi

1. **Tách điều phối (`payment`) và ghi sổ (`ledger`) trong cùng 1 ACID Boundary:** `ledger` quản lý tài khoản (`CASA`, `SAVING`, `SYSTEM_*`), `holds` và bút toán kép bất biến; `payment` quản lý vòng đời lệnh, idempotency và định tuyến kênh.
2. **Số dư Kép có Dấu vết (`ledger_balance`, `held_balance` & `ledger.holds`):**
   $$\text{Available Balance} = \text{ledger\_balance} - \text{held\_balance}$$
   Mọi khoản phong tỏa gắn chặt với 1 dòng `ledger.holds`, chặn tuyệt đối double-release và double-settlement.
3. **Không giữ DB Lock khi gọi Mạng ngoài (Two-Phase Hold & Settle):** Trong `bank-core-service`, cấm dùng `@Transactional` bọc ngoài HTTP/gRPC. Bắt buộc tách TX #1 và TX #2 bằng `TransactionTemplate`.
4. **Chống Hot-Row Contention bằng Sharded System Accounts (16 Shards):** Cả 4 loại tài khoản hệ thống có tần suất ghi cao (`SYSTEM_NAPAS_CLEARING`, `SYSTEM_CARD_CLEARING`, `SYSTEM_FEE_REVENUE`, `SYSTEM_INTEREST_EXPENSE`) đều chia **16 shards (`0..15`)** theo:
   $$\text{shard} = \text{hash}(\text{reference\_id}) \bmod 16$$
   Riêng tiền gửi tiết kiệm mở **1 tài khoản `SAVING` riêng cho từng sổ tiết kiệm** (chuẩn Core Banking, vừa theo dõi trực tiếp từng hợp đồng vừa không tạo hot-row).
5. **Sổ cái Bất biến Cưỡng chế ở tầng PostgreSQL:** Ràng buộc dấu `DEBIT`/`CREDIT`, trigger `APPEND-ONLY`, trigger `created_xid = pg_current_xact_id()` cấm chèn posting vào chứng từ cũ, và `DEFERRABLE` trigger kiểm tra $\sum \text{amount} = 0$ khi `COMMIT`.
6. **Zero-Trust AI Copilot & Trusted Approval Sheet:** AI không nhận `user_id` trong tool schema, chỉ thấy `masked_pan`, và Angular tự fetch `display_summary` gốc từ `bank-core-service`.

---

## 5. Sơ đồ Kiến trúc Tổng thể (System Topology)

```mermaid
flowchart TB
    subgraph Client ["Client & External Simulator Layer"]
        WEB["Web & Mobile PWA — Angular 19 + Ionic 8 (Banking UI, GL Trial Balance & AI Chat)"]
        SIM["Napas 24/7 & Visa POS Simulator (Go) — Fault Toggle 200 / 422 / 504"]
    end

    subgraph Edge ["API Gateway Layer"]
        GW["API Gateway (Go) — Rate Limit • JWT Auth • Reverse Proxy"]
    end

    subgraph Services ["Microservices Layer"]
        ID["1. identity-service (Go) — JWT, Step-up PIN, CIF, Beneficiaries"]
        CORE["2. bank-core-service (Java 21) — ACID Core: CASA, Napas 2-Phase, Visa Card 2-Phase, Term Savings & GL"]
        TXOPS["3. transaction-ops-service (Go) — CQRS Read Model, Categorizer, WS Ticket, Audit"]
        AI["4. agent-copilot-service (Python) — LangGraph, gRPC Tools, Log Redaction"]
    end

    subgraph Infra ["Data & Messaging Infrastructure"]
        PG["PostgreSQL 16 — 4 Logical DBs (identity | bank_core | tx_read | copilot)"]
        REDIS["Redis 7 — PIN Rate-Limit • WS Tickets • Streams • PubSub"]
    end

    WEB -->|"REST API (HTTPS)"| GW
    WEB <-->|"WebSocket (One-Time Ticket)"| GW
    WEB <-->|"SSE Stream (Copilot Chat)"| GW

    CORE -->|"HTTP REST (Inquiry & Napas Transfer)"| SIM
    SIM -->|"Webhook (HMAC-SHA256 + Timestamp)"| GW

    GW -->|"REST + x-internal-token"| ID
    GW -->|"REST / Webhook + x-internal-token"| CORE
    GW -->|"REST / WS + x-internal-token"| TXOPS
    GW -->|"REST / SSE + x-internal-token"| AI

    ID -->|"gRPC: ProvisionUserAccount"| CORE
    CORE -->|"gRPC: VerifyTransactionPin"| ID
    AI -->|"gRPC: SearchBeneficiaries"| ID
    AI -->|"gRPC: Overview / Lookup / Cards / Savings / Drafts"| CORE
    AI -->|"gRPC: Cashflow / SearchTransactions"| TXOPS

    ID --> PG
    ID --> REDIS
    CORE --> PG
    TXOPS --> PG
    TXOPS <--> REDIS
    AI --> PG

    CORE -.->|"Transactional Outbox -> Redis Streams"| REDIS
    REDIS -.->|"Consumer Group"| TXOPS
```

---

## 6. Kiến trúc Nội bộ, Design Patterns & Cấu trúc Monorepo

### 6.1. Kiến trúc Nội bộ Từng Khối Dịch vụ

| Khối Dịch vụ | Kiến trúc Nội bộ | Quy tắc Tổ chức & Biên giới Module |
| :--- | :--- | :--- |
| **`bank-core` (Java 21)** | Modular Hexagonal Architecture (Package-by-Module + Ports & Adapters) | 4 modules khớp 4 schemas (`ledger`, `payment`, `risk`, `products`). Trong `products` có 2 sub-packages độc lập: `cards` (Thẻ ảo Visa 2 pha) và `savings` (Sổ tiết kiệm & tính lãi `Actual/365`). Mọi ghi sổ đều đi qua `LedgerPort`. |
| **`go-platform` (Go 1.23)** | Pragmatic Layered Architecture (Single `go.mod`, Multi-binary `cmd/`) | Gom `gateway`, `identity`, `txops`, `simulator` chung 1 Go Module dùng chung `internal/pkg` (JWT, Internal Auth Middleware, gRPC Auth, `slog` Redactor, Redis). |
| **`agent-copilot` (Python 3.12)** | Stateful Graph-Orchestrated Architecture | `api` (FastAPI SSE + Middleware trích `user_id` vào `ContextVar`) → `graph` (LangGraph `StateGraph` + `AsyncPostgresSaver`) → `tools` (Pydantic schemas sạch `user_id` gọi Async gRPC). |
| **`web-mobile` (Angular 19 + Ionic)** | Feature-Based Standalone & Signals Store | `core/` (Interceptors, WS Ticket Client, SSE Client, Signal Stores) và `features/` (`auth`, `dashboard`, `transfers`, `cards`, `savings`, `transactions`, `gl-audit`, `simulator`, `copilot`). |

### 6.2. Hệ thống Design Patterns Trọng tâm

| Design Pattern | Vị trí Áp dụng | Bài toán Giải quyết |
| :--- | :--- | :--- |
| **Transactional Outbox** | `bank-core` (`ledger.outbox_events`) | Ghi sổ cái & phát sự kiện Redis Streams nguyên tử, chống mất event khi Redis sập. |
| **CQRS** | `bank-core` → `txops` | Tách ghi sổ kép chuẩn hóa khỏi đọc lịch sử/sao kê/phân tích chi tiêu. |
| **Two-Phase Hold & Settle** | `bank-core` (`payment` + `ledger.holds`) | Phong tỏa số dư khả dụng trước I/O mạng (Napas/POS), không giữ DB lock. |
| **Idempotency State Machine** | `bank-core` (`idempotency_keys`) & `txops` | Chống trừ tiền 2 lần khi retry & khử trùng sự kiện consumer (`processed_events`). |
| **Hot-Row Sharding** | `bank-core` (`ledger.accounts` 16 shards) | Phân tải khóa dòng trên tài khoản Clearing, Fee Revenue và Interest Expense. |
| **Finite State Machine** | `PaymentOrder`, `Hold` & `SavingBook` | Khóa cứng chuyển trạng thái hợp lệ (cấm chuyển ngược `SETTLED → REVERSED` hay tất toán sổ đã đóng). |
| **Strategy Pattern** | `PaymentRailStrategy`, `InterestPolicy`, `CategoryMatcher` | Đa hình hóa kênh thanh toán, chính sách tính lãi đúng hạn/trước hạn và luật phân loại giao dịch. |
| **Out-of-Band HITL** | `copilot` + `angular-ui` + `bank-core` | AI tạo draft, Angular fetch `display_summary` gốc từ Core và gửi PIN thẳng về Core. |

### 6.3. Cấu trúc Thư mục Monorepo

```text
nexus-banking-monorepo/
├── Makefile                          # make proto, make infra-up, make migrate, make test-k6
├── docker-compose.yml                # Postgres 16 (4 DBs), Redis 7 + services
├── buf.yaml
├── buf.gen.yaml                      # Sinh gRPC stubs cho Java, Go và Python
├── .env.example
│
├── contracts/
│   ├── proto/banking/v2/internal.proto
│   ├── events/ledger_events.schema.json
│   └── openapi/gateway.v1.yaml
│
├── deploy/
│   ├── postgres/00-init-multi-db.sql
│   └── k6/
│       ├── concurrent_withdraw.js
│       ├── cross_transfer_deadlock.js
│       └── napas_timeout_recon.js
│
├── services/
│   ├── bank-core/                    # Java 21 + Spring Boot 3.3 (Gradle)
│   │   ├── Dockerfile
│   │   ├── build.gradle.kts
│   │   └── src/main/
│   │       ├── resources/db/migration/ # V1__init_schemas.sql, V2__seed_system_accounts_and_shards.sql
│   │       └── java/com/nexus/core/
│   │           ├── common/           # LockOrdering, CanonicalError, InternalAuthFilter/Interceptor
│   │           ├── ledger/           # LedgerPort, Hold, TrialBalanceService, JdbcLedgerRepository
│   │           ├── payment/          # IdempotencyService, FinalizeNapasOrderUseCase, RailStrategies
│   │           ├── risk/             # LimitService (Asia/Ho_Chi_Minh business date)
│   │           ├── products/
│   │           │   ├── cards/        # VirtualCardService (Authorize / Capture / Void / Lock)
│   │           │   └── savings/      # SavingBookService (Open / Settle / InterestCalculator Actual/365)
│   │           ├── adapters/         # REST Controllers (incl. /admin/ledger/trial-balance), Webhooks, gRPC
│   │           └── workers/          # OutboxPublisherWorker, ReconAndExpiryWorker, LedgerAuditWorker
│   │
│   ├── go-platform/                  # Go 1.23 (1 go.mod -> 4 binaries)
│   │   ├── Dockerfile
│   │   ├── go.mod
│   │   ├── sqlc.yaml
│   │   ├── cmd/{gateway,identity,txops,simulator}/main.go
│   │   ├── db/{identity,txops}/      # migrations/ & queries/
│   │   └── internal/
│   │       ├── gen/banking/v2/
│   │       ├── pkg/                  # jwtauth, internalauth, grpcauth, slogredact, redisstream, apperror
│   │       ├── gateway/
│   │       ├── identity/             # Argon2id PIN + ProvisionUserAccount client
│   │       ├── txops/                # consumer/, categorizer/, ws/ (One-Time Ticket), repo/
│   │       └── simulator/            # Napas & POS mock + HMAC Webhook dispatcher
│   │
│   └── agent-copilot/                # Python 3.12 + FastAPI + LangGraph
│       ├── Dockerfile
│       ├── pyproject.toml
│       └── app/
│           ├── core/                 # Config, InternalAuth ContextVar, Log Redaction
│           ├── gen/banking/v2/
│           ├── grpc_clients/
│           ├── tools/                # Read Tools & Draft Tools (Transfer, Card, Saving)
│           ├── graph/                # LangGraph StateGraph & AsyncPostgresSaver
│           └── api/                  # POST /chat (SSE)
│
└── apps/
    └── web-mobile/                   # Angular 19 + Ionic 8 + TailwindCSS + PWA
        └── src/app/
            ├── core/                 # Interceptors, WS Ticket, SSE, AccountStore (Signals)
            ├── layout/               # Adaptive Shell (Desktop Split-Pane vs Mobile Ion-Tabs)
            └── features/
                ├── auth/             # Login, Register, Setup PIN
                ├── dashboard/        # CASA Available/Held + Total Savings + Cashflow Chart
                ├── transfers/        # Chuyển nội bộ & Napas 24/7 + Session Idempotency-Key
                ├── cards/            # Thẻ ảo Visa, Lock/Unlock, Limit Slider
                ├── savings/          # Mở sổ tiết kiệm, Danh sách sổ, Tất toán & Nút Tua ngày đáo hạn (Dev)
                ├── transactions/     # Sao kê lọc theo Category (incl. SAVING) & Rail
                ├── gl-audit/         # Màn hình Bảng Cân đối Sổ cái Tổng (Live Bank Trial Balance)
                ├── simulator/        # Bảng điều khiển Napas Fault (200/422/504) & Quẹt POS
                └── copilot/          # Chat Panel, TrustedApprovalSheet (IonModal), PinPad
```

---

## 7. Đặc tả Microservices & Bảo mật Giao tiếp Nội bộ

### 7.1. `bank-core-service` (Java 21 + Spring Boot 3 — `bank_core_db`)
* Giới hạn container `mem_limit: 512m`, `JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0"`, bật `spring.threads.virtual.enabled=true` (gắn `Executors.newVirtualThreadPerTaskExecutor()` cho gRPC Server Builder).
* Truy vấn SQL tường minh qua `JdbcClient` (`BIGINT ↔ long`), kiểm soát transaction tường minh qua `TransactionTemplate`.
* **Endpoint Bảng Cân đối Sổ cái Tổng (`GET /api/v1/admin/ledger/trial-balance`):** Tổng hợp realtime số dư theo từng `account_type` (`CASA`, `SAVING`, `SYSTEM_NAPAS_CLEARING`, `SYSTEM_CARD_CLEARING`, `SYSTEM_FEE_REVENUE`, `SYSTEM_INTEREST_EXPENSE`, `SYSTEM_TREASURY`), tính lợi nhuận ròng ngân hàng (`Fee Revenue - Interest Expense`) và chứng minh tổng toàn hệ thống `== 0`.
* **3 Scheduled Workers:**
  1. **Outbox Publisher:** Poll `ledger.outbox_events WHERE published_at IS NULL` bằng `FOR UPDATE SKIP LOCKED` → Redis Streams `stream:banking:events`.
  2. **Reconciliation & Hold Expiry Worker:** Đối soát Napas `UNKNOWN_RECON` theo exponential backoff; tự giải tỏa các `CARD_POS_AUTH` quá hạn `expires_at`.
  3. **Ledger Audit Worker:** Kiểm tra định kỳ 3 bất biến: $\sum \text{ledger\_postings.amount} = 0$, `accounts.ledger_balance == SUM(postings)`, và `accounts.held_balance == SUM(active holds)`. Lệch lập tức chuyển `FROZEN` và log `CRITICAL`.

### 7.2. `identity-service` (Go — `identity_db`)
* JWT Access Token (15 phút) + Refresh Token lưu hash SHA-256 có thu hồi.
* Gọi gRPC `ProvisionUserAccount(user_id, full_name)` sang `bank-core-service` ngay sau khi đăng ký thành công (idempotent theo `user_id`).
* Step-up PIN 6 số (`Argon2id`) + Redis rate-limit khóa 15 phút nếu sai 5 lần liên tiếp; quản lý CIF & Danh bạ người nhận.

### 7.3. `transaction-ops-service` (Go — `tx_read_db`)
* Tiêu thụ `stream:banking:events` qua Consumer Group `cg:tx-ops`, khử trùng bằng `processed_events(event_id)`.
* Phân loại tự động rule-based (`FOOD`, `HOUSING`, `SHOPPING`, `TRANSFER`, `SAVING`, `UTILITIES`, `FEE`), sao kê, `audit_logs`.
* **WebSocket One-Time Ticket Auth:** `POST /api/v1/ws-ticket` (có JWT) cấp mã ticket dùng 1 lần lưu Redis (`TTL 30s`, tiêu thụ bằng `GETDEL`) để mở `wss://.../ws?ticket=...`, không bao giờ truyền JWT trên URL.

### 7.4. `agent-copilot-service` (Python — `copilot_memory_db`)
* LangGraph `StateGraph` + `AsyncPostgresSaver`, gọi Async gRPC sang 3 service, có Log Redaction Filter che JWT/PIN/số thẻ.

### 7.5. Bảo mật Giao tiếp Nội bộ (Internal Zero-Trust)
* Cổng gRPC (`:50051`, `:50052`, `:50053`) và HTTP backend chỉ mở trên Docker internal network.
* **Bắt buộc kiểm tra `x-internal-token` ở cả HTTP REST nội bộ lẫn gRPC** để không thể giả mạo `x-user-id` trong mạng nội bộ.

---

## 8. Thiết kế Cơ sở Dữ liệu (DDL)

> **Quy ước:** Tiền dùng `BIGINT` (VNĐ); thời gian dùng `TIMESTAMPTZ` (UTC); ngày hạn mức & ngày sổ tiết kiệm dùng `(NOW() AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE`. Mọi khoản cấp vốn ban đầu vào CASA bắt buộc ghi bút toán kép từ `SYSTEM_TREASURY`.

### 8.1. Database `bank_core_db`

```sql
CREATE SCHEMA IF NOT EXISTS ledger;
CREATE SCHEMA IF NOT EXISTS payment;
CREATE SCHEMA IF NOT EXISTS risk;
CREATE SCHEMA IF NOT EXISTS products;

-- ============================================================================
-- 1. SCHEMA: LEDGER (General Ledger — Tài khoản Khách hàng & Hệ thống)
-- ============================================================================
CREATE TABLE ledger.accounts (
    id                UUID PRIMARY KEY,
    user_id           UUID,                 -- NULL cho tài khoản hệ thống SYSTEM_*
    account_number    VARCHAR(30) UNIQUE NOT NULL,
    holder_name       VARCHAR(100) NOT NULL,-- Tên chủ TK đồng bộ từ identity hoặc tên TK hệ thống
    account_type      VARCHAR(30) NOT NULL DEFAULT 'CASA'
                      CHECK (account_type IN (
                          'CASA',                    -- Customer Liability: Tiền gửi thanh toán
                          'SAVING',                  -- Customer Liability: Tiền gửi có kỳ hạn (1 TK / sổ)
                          'SYSTEM_TREASURY',         -- Nguồn vốn khởi tạo ngân hàng
                          'SYSTEM_NAPAS_CLEARING',   -- Bù trừ Napas (16 shards)
                          'SYSTEM_CARD_CLEARING',    -- Bù trừ Thẻ Visa (16 shards)
                          'SYSTEM_FEE_REVENUE',      -- P&L Doanh thu phí (16 shards)
                          'SYSTEM_INTEREST_EXPENSE'  -- P&L Chi phí trả lãi tiết kiệm (16 shards)
                      )),
    shard_index       SMALLINT CHECK (shard_index IS NULL OR (shard_index >= 0 AND shard_index < 16)),
    currency          CHAR(3) NOT NULL DEFAULT 'VND',
    ledger_balance    BIGINT NOT NULL DEFAULT 0,
    held_balance      BIGINT NOT NULL DEFAULT 0,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_customer_balances CHECK (
        account_type NOT IN ('CASA', 'SAVING')
        OR (held_balance >= 0 AND ledger_balance >= held_balance)
    )
);
CREATE UNIQUE INDEX idx_accounts_casa_user
    ON ledger.accounts (user_id)
    WHERE account_type = 'CASA';
CREATE INDEX idx_accounts_saving_user
    ON ledger.accounts (user_id)
    WHERE account_type = 'SAVING';
CREATE UNIQUE INDEX idx_accounts_system_shard
    ON ledger.accounts (account_type, shard_index)
    WHERE shard_index IS NOT NULL;

CREATE TABLE ledger.holds (
    id                UUID PRIMARY KEY,
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    reference_type    VARCHAR(30) NOT NULL CHECK (reference_type IN ('NAPAS_OUT', 'CARD_POS_AUTH')),
    reference_id      UUID NOT NULL,
    amount_vnd        BIGINT NOT NULL CHECK (amount_vnd > 0),
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'CAPTURED', 'RELEASED', 'EXPIRED')),
    expires_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at       TIMESTAMPTZ,
    UNIQUE (reference_type, reference_id)
);
CREATE INDEX idx_holds_account_active ON ledger.holds (account_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_holds_expiry ON ledger.holds (expires_at) WHERE status = 'ACTIVE' AND expires_at IS NOT NULL;

CREATE TABLE ledger.journal_entries (
    id                UUID PRIMARY KEY,
    reference_type    VARCHAR(30) NOT NULL
                      CHECK (reference_type IN (
                          'TREASURY_FUNDING', 'INTERNAL_TRANSFER',
                          'NAPAS_OUT', 'NAPAS_IN', 'CARD_POS_CAPTURE',
                          'SAVING_OPEN', 'SAVING_SETTLE'
                      )),
    reference_id      UUID NOT NULL,
    description       TEXT,
    initiated_by      VARCHAR(20) NOT NULL DEFAULT 'USER_UI'
                      CHECK (initiated_by IN ('USER_UI', 'AI_COPILOT', 'WEBHOOK', 'RECON_WORKER', 'SYSTEM_SEED')),
    created_xid       xid8 NOT NULL DEFAULT pg_current_xact_id(),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (reference_type, reference_id)
);

CREATE TABLE ledger.ledger_postings (
    id                UUID PRIMARY KEY,
    journal_id        UUID NOT NULL REFERENCES ledger.journal_entries(id),
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    entry_type        VARCHAR(10) NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount            BIGINT NOT NULL,
    balance_after     BIGINT NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_posting_sign CHECK (
        (entry_type = 'DEBIT'  AND amount < 0) OR
        (entry_type = 'CREDIT' AND amount > 0)
    )
);
CREATE INDEX idx_postings_journal_id ON ledger.ledger_postings (journal_id);
CREATE INDEX idx_postings_account_created ON ledger.ledger_postings (account_id, created_at DESC);

-- Trigger 1: Cấm UPDATE/DELETE trên journal_entries và ledger_postings
CREATE OR REPLACE FUNCTION ledger.prevent_ledger_mutation() RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Ledger tables are strictly append-only; UPDATE/DELETE is forbidden on %', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_entries_immutable
    BEFORE UPDATE OR DELETE ON ledger.journal_entries
    FOR EACH ROW EXECUTE FUNCTION ledger.prevent_ledger_mutation();

CREATE TRIGGER trg_ledger_postings_immutable
    BEFORE UPDATE OR DELETE ON ledger.ledger_postings
    FOR EACH ROW EXECUTE FUNCTION ledger.prevent_ledger_mutation();

-- Trigger 2: Cấm chèn thêm posting vào journal đã commit ở transaction trước
CREATE OR REPLACE FUNCTION ledger.enforce_posting_same_tx() RETURNS TRIGGER AS $$
DECLARE
    v_journal_xid xid8;
BEGIN
    SELECT created_xid INTO v_journal_xid
      FROM ledger.journal_entries
     WHERE id = NEW.journal_id;

    IF v_journal_xid IS DISTINCT FROM pg_current_xact_id() THEN
        RAISE EXCEPTION 'Cannot append postings to a previously committed journal %', NEW.journal_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_postings_same_tx
    BEFORE INSERT ON ledger.ledger_postings
    FOR EACH ROW EXECUTE FUNCTION ledger.enforce_posting_same_tx();

-- Trigger 3: Kiểm tra đúng 1 lần mỗi journal khi COMMIT (count >= 2 và sum = 0)
CREATE OR REPLACE FUNCTION ledger.assert_journal_balanced_on_commit() RETURNS TRIGGER AS $$
DECLARE
    v_sum   BIGINT;
    v_count INT;
BEGIN
    SELECT COALESCE(SUM(amount), 0), COUNT(*)
      INTO v_sum, v_count
      FROM ledger.ledger_postings
     WHERE journal_id = NEW.id;

    IF v_count < 2 OR v_sum <> 0 THEN
        RAISE EXCEPTION 'Unbalanced or empty journal %: postings_count=%, sum=%', NEW.id, v_count, v_sum;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_assert_journal_balanced
    AFTER INSERT ON ledger.journal_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION ledger.assert_journal_balanced_on_commit();

CREATE TABLE ledger.outbox_events (
    id                UUID PRIMARY KEY,
    aggregate_id      UUID NOT NULL,
    event_type        VARCHAR(50) NOT NULL,
    payload           JSONB NOT NULL,
    retry_count       INT NOT NULL DEFAULT 0,
    published_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_outbox_unpublished
    ON ledger.outbox_events (created_at ASC)
    WHERE published_at IS NULL;

-- ============================================================================
-- 2. SCHEMA: PAYMENT
-- ============================================================================
CREATE TABLE payment.idempotency_keys (
    user_id           UUID NOT NULL,
    idempotency_key   VARCHAR(100) NOT NULL,
    request_hash      CHAR(64) NOT NULL,    -- SHA-256 của payload nghiệp vụ (LOẠI TRỪ raw_pin)
    status            VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS'
                      CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),
    response_code     INT,
    response_body     JSONB,
    locked_until      TIMESTAMPTZ NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, idempotency_key)
);

CREATE TABLE payment.pending_actions (
    id                UUID PRIMARY KEY,
    user_id           UUID NOT NULL,
    action_type       VARCHAR(30) NOT NULL
                      CHECK (action_type IN (
                          'TRANSFER_INTERNAL', 'TRANSFER_NAPAS',
                          'OPEN_SAVING', 'TOGGLE_CARD', 'UPDATE_CARD_LIMIT'
                      )),
    payload_json      JSONB NOT NULL,
    display_summary   JSONB NOT NULL,       -- Dữ liệu gốc do Core tạo cho Trusted Approval Sheet
    status            VARCHAR(20) NOT NULL DEFAULT 'PENDING_PIN'
                      CHECK (status IN ('PENDING_PIN', 'EXECUTING', 'EXECUTED', 'FAILED', 'EXPIRED', 'CANCELLED')),
    execution_result  JSONB,
    source            VARCHAR(20) NOT NULL DEFAULT 'AI_COPILOT',
    expires_at        TIMESTAMPTZ NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_pending_actions_user ON payment.pending_actions (user_id, created_at DESC);

CREATE TABLE payment.payment_orders (
    id                          UUID PRIMARY KEY,
    user_id                     UUID NOT NULL,
    account_id                  UUID NOT NULL REFERENCES ledger.accounts(id), -- Luôn là CASA của user_id
    direction                   VARCHAR(5) NOT NULL CHECK (direction IN ('OUT', 'IN')),
    rail_type                   VARCHAR(20) NOT NULL
                                CHECK (rail_type IN ('INTERNAL', 'NAPAS_247', 'NAPAS_INBOUND', 'CARD_POS')),
    counterparty_bank_code      VARCHAR(20),
    counterparty_account_number VARCHAR(30) NOT NULL,
    counterparty_account_name   VARCHAR(100) NOT NULL,
    amount_vnd                  BIGINT NOT NULL CHECK (amount_vnd > 0),
    fee_vnd                     BIGINT NOT NULL DEFAULT 0 CHECK (fee_vnd >= 0),
    usage_date                  DATE NOT NULL,    -- Ngày nghiệp vụ VN lúc tạo lệnh
    status                      VARCHAR(25) NOT NULL
                                CHECK (status IN ('INITIATED', 'FUNDS_HELD', 'SETTLED', 'REVERSED', 'FAILED', 'UNKNOWN_RECON')),
    external_trace_id           VARCHAR(100) UNIQUE,
    card_id                     UUID,
    failure_reason              TEXT,
    note                        TEXT,
    initiated_by                VARCHAR(20) NOT NULL DEFAULT 'USER_UI',
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_payment_orders_recon
    ON payment.payment_orders (updated_at ASC)
    WHERE status = 'UNKNOWN_RECON';
CREATE INDEX idx_payment_orders_user ON payment.payment_orders (user_id, created_at DESC);

CREATE TABLE payment.webhook_events (
    webhook_id        VARCHAR(100) PRIMARY KEY,
    source            VARCHAR(30) NOT NULL,
    event_type        VARCHAR(50) NOT NULL,
    received_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 3. SCHEMA: RISK
-- ============================================================================
CREATE TABLE risk.account_limits (
    account_id        UUID PRIMARY KEY REFERENCES ledger.accounts(id),
    per_tx_limit_vnd  BIGINT NOT NULL DEFAULT 50000000 CHECK (per_tx_limit_vnd > 0),
    daily_limit_vnd   BIGINT NOT NULL DEFAULT 200000000 CHECK (daily_limit_vnd > 0),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE risk.daily_usage (
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    usage_date        DATE NOT NULL,
    used_amount_vnd   BIGINT NOT NULL DEFAULT 0 CHECK (used_amount_vnd >= 0),
    PRIMARY KEY (account_id, usage_date)
);

-- ============================================================================
-- 4. SCHEMA: PRODUCTS (Thẻ ảo Visa 2 Pha & Sổ Tiết kiệm Có kỳ hạn)
-- ============================================================================
CREATE TABLE products.virtual_cards (
    id                UUID PRIMARY KEY,
    account_id        UUID NOT NULL REFERENCES ledger.accounts(id),
    user_id           UUID NOT NULL,
    masked_pan        VARCHAR(19) NOT NULL,
    card_token_hash   VARCHAR(128) UNIQUE NOT NULL,
    per_tx_limit_vnd  BIGINT NOT NULL DEFAULT 10000000 CHECK (per_tx_limit_vnd > 0),
    online_enabled    BOOLEAN NOT NULL DEFAULT TRUE,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'LOCKED', 'CLOSED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_virtual_cards_user ON products.virtual_cards (user_id);

CREATE TABLE products.saving_books (
    id                     UUID PRIMARY KEY,
    user_id                UUID NOT NULL,
    source_casa_account_id UUID NOT NULL REFERENCES ledger.accounts(id),
    saving_account_id      UUID UNIQUE NOT NULL REFERENCES ledger.accounts(id), -- TK loại SAVING trên Sổ cái
    book_number            VARCHAR(30) UNIQUE NOT NULL,                        -- VD: SAV202612140001
    principal_amount_vnd   BIGINT NOT NULL CHECK (principal_amount_vnd >= 1000000),
    term_months            INT NOT NULL CHECK (term_months IN (1, 3, 6, 12)),
    annual_rate_bps        INT NOT NULL CHECK (annual_rate_bps > 0),           -- 450=4.5%, 500=5.0%, 550=5.5%, 620=6.2%
    early_rate_bps         INT NOT NULL DEFAULT 10 CHECK (early_rate_bps >= 0),-- 10 = 0.10%/năm không kỳ hạn
    opened_date            DATE NOT NULL,                                      -- Ngày VN (Asia/Ho_Chi_Minh)
    maturity_date          DATE NOT NULL,
    status                 VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                           CHECK (status IN ('ACTIVE', 'SETTLED', 'EARLY_SETTLED')),
    actual_interest_vnd    BIGINT NOT NULL DEFAULT 0 CHECK (actual_interest_vnd >= 0),
    settled_date           DATE,
    open_journal_id        UUID NOT NULL REFERENCES ledger.journal_entries(id),
    settle_journal_id      UUID REFERENCES ledger.journal_entries(id),
    created_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_maturity_after_open CHECK (maturity_date > opened_date)
);
CREATE INDEX idx_saving_books_user ON products.saving_books (user_id, created_at DESC);
```

### 8.2. Database `identity_db` và `tx_read_db`

```sql
-- ==================== DATABASE: identity_db ====================
CREATE TABLE users (
    id                UUID PRIMARY KEY,
    email             VARCHAR(150) UNIQUE NOT NULL,
    phone             VARCHAR(20) UNIQUE NOT NULL,
    password_hash     TEXT NOT NULL,
    pin_hash          TEXT,
    full_name         VARCHAR(100) NOT NULL,
    kyc_status        VARCHAR(20) NOT NULL DEFAULT 'VERIFIED',
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE refresh_tokens (
    id                UUID PRIMARY KEY,
    user_id           UUID NOT NULL REFERENCES users(id),
    token_hash        CHAR(64) UNIQUE NOT NULL,
    expires_at        TIMESTAMPTZ NOT NULL,
    revoked_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE beneficiaries (
    id                    UUID PRIMARY KEY,
    user_id               UUID NOT NULL REFERENCES users(id),
    alias_name            VARCHAR(100) NOT NULL,
    full_name             VARCHAR(100) NOT NULL,
    bank_code             VARCHAR(20) NOT NULL DEFAULT 'INTERNAL',
    target_account_number VARCHAR(30) NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, bank_code, target_account_number)
);

-- ==================== DATABASE: tx_read_db ====================
CREATE TABLE processed_events (
    event_id          VARCHAR(100) PRIMARY KEY,
    processed_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE user_transactions (
    id                UUID PRIMARY KEY,
    journal_id        UUID NOT NULL,
    payment_order_id  UUID,                 -- NULL với giao dịch SAVING_OPEN / SAVING_SETTLE (dùng saving_book_id)
    saving_book_id    UUID,
    user_id           UUID NOT NULL,
    account_number    VARCHAR(30) NOT NULL,
    direction         VARCHAR(5) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    rail_type         VARCHAR(20) NOT NULL
                      CHECK (rail_type IN ('INTERNAL', 'NAPAS_247', 'NAPAS_INBOUND', 'CARD_POS', 'SAVING_OPEN', 'SAVING_SETTLE')),
    amount_vnd        BIGINT NOT NULL,
    fee_vnd           BIGINT NOT NULL DEFAULT 0,
    interest_vnd      BIGINT NOT NULL DEFAULT 0,
    balance_after_vnd BIGINT NOT NULL,
    counterparty_bank VARCHAR(20),
    counterparty_acc  VARCHAR(30),
    counterparty_name VARCHAR(100),
    category          VARCHAR(30) NOT NULL, -- FOOD | HOUSING | SHOPPING | TRANSFER | SAVING | UTILITIES | FEE
    note              TEXT,
    initiated_by      VARCHAR(20) NOT NULL,
    occurred_at       TIMESTAMPTZ NOT NULL,
    UNIQUE (journal_id, user_id, direction)
);
CREATE INDEX idx_user_tx_timeline ON user_transactions (user_id, occurred_at DESC);
CREATE INDEX idx_user_tx_category ON user_transactions (user_id, category, occurred_at DESC);

CREATE TABLE audit_logs (
    id                UUID PRIMARY KEY,
    user_id           UUID,
    actor             VARCHAR(30) NOT NULL,
    action            VARCHAR(50) NOT NULL,
    metadata          JSONB NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

---

## 9. Cơ chế Hạch toán: Nội bộ, Napas 24/7, Thẻ Visa POS & Sổ Tiết kiệm

### 9.1. Giao thức API Idempotency (Trước `VerifyTransactionPin`, Không kẹt khi Sai PIN)
Áp dụng cho mọi endpoint biến động tiền (`POST /transfers`, `POST /savings`, `POST /savings/{id}/settle`, `POST /payments/actions/confirm`):
1. Tính `request_hash = SHA256(method + path + canonical_business_payload)` — **loại trừ hoàn toàn `raw_pin`**.
2. `INSERT INTO payment.idempotency_keys (...) VALUES (..., 'IN_PROGRESS', NOW() + '60s') ON CONFLICT (user_id, idempotency_key) DO NOTHING`.
3. Nếu đã tồn tại: khác `request_hash` → `409 IDEMPOTENCY_PAYLOAD_MISMATCH`; `COMPLETED` → trả ngay response cũ (không gọi lại `VerifyTransactionPin`); `IN_PROGRESS` → `409 REQUEST_IN_PROGRESS`.
4. Nếu mới chiếm quyền → gọi `VerifyTransactionPin`:
   * **Sai PIN (`PIN_INVALID` / `PIN_LOCKED`) hoặc lỗi validation trước khi chạm tiền:** Xóa ngay dòng `idempotency_keys` rồi trả `401/423/400` để user nhập lại PIN đúng với cùng key.
   * **PIN hợp lệ:** Chạy hạch toán và cập nhật `COMPLETED`.

### 9.2. Chuyển khoản Nội bộ (`INTERNAL` — 1 Pha Nguyên tử)
1. Xác thực PIN qua gRPC `identity-service` ngoài DB Transaction.
2. Mở 1 ACID TX (`TransactionTemplate`): khóa `(source, target)` theo `account_id ASC` (`FOR UPDATE`), kiểm tra `ACTIVE`, `available_balance >= amount`, hạn mức ngày VN → cập nhật số dư & `daily_usage` → ghi `journal_entries` + 2 postings (`DEBIT` gửi `-amount`, `CREDIT` nhận `+amount`) → ghi `payment_orders (OUT, SETTLED)` + Outbox → `COMMIT`.

### 9.3. Chuyển khoản Liên ngân hàng (`NAPAS_247` — 2 Pha & Biểu phí Theo Ngưỡng)
* **Biểu phí:** `< 10.000.000đ` miễn phí (`fee_vnd = 0`, 2 chân); `≥ 10.000.000đ` thu `2.200đ` (3 chân).
* **Pha 1 (`FUNDS_HELD`, TX #1):** Khóa CASA + `daily_usage(usage_date_vn)`, check `available_balance >= amount + fee`, tạo `payment_orders` + `ledger.holds (ACTIVE, amount + fee)`, tăng `held_balance += (amount + fee)` & `daily_usage += amount` → `COMMIT`.
* **Gọi mạng ngoài:** `POST /napas/v1/transfers` kèm `client_ref = payment_order.id` ngoài DB TX.
* **Pha 2 (`finalizeNapasOrder` — dùng chung HTTP response, Webhook & Recon Worker):** Khóa `payment_orders` + `ledger.holds` (`FOR UPDATE`), guard `order.status IN ('FUNDS_HELD', 'UNKNOWN_RECON')` & `hold.status = 'ACTIVE'`, chọn shard `hash(order.id) % 16`, khóa các tài khoản theo `account_id ASC`:

| Kết quả Napas | Hành động TX #2 | Tác động Sổ cái & Hạn mức |
| :--- | :--- | :--- |
| **`200 SUCCESS`** | `hold → CAPTURED`, `order → SETTLED` | Trừ `held_balance` & `ledger_balance` đi `(amount + fee)`. Ghi 3 chân: `DEBIT` CASA `-(amount + fee)`, `CREDIT SYS_NAPAS_{shard}` `+amount`, (nếu `fee > 0`) `CREDIT SYS_FEE_{shard}` `+fee`. Đẩy Outbox. |
| **`422 REJECTED`** | `hold → RELEASED`, `order → REVERSED` | Giảm `held_balance -= (amount + fee)`. Hoàn `daily_usage` theo đúng `order.usage_date`. Đẩy `PaymentReversed`. |
| **`504 TIMEOUT`** | `order → UNKNOWN_RECON` | Giữ nguyên `hold = ACTIVE` và `held_balance`. Recon Worker poll `GET /napas/v1/transfers/by-ref/{order_id}` chốt sau. |

### 9.4. Napas Inbound & Thẻ ảo Visa POS (2 Pha)
Mọi Webhook từ Simulator bắt buộc kiểm tra **HMAC-SHA256**, `X-Timestamp` (±5 phút) và `INSERT payment.webhook_events(webhook_id)` chống Replay:
* **Napas Inbound:** Khóa CASA nhận + `SYS_NAPAS_{shard}` (`account_id ASC`) → `DEBIT SYS_NAPAS_{shard}` / `CREDIT CASA` → ghi `payment_orders (direction = 'IN', NAPAS_INBOUND, SETTLED)` + Outbox.
* **Visa POS Pha 1 (`Authorize`):** Thẻ `LOCKED` → `403 CARD_LOCKED`. Hợp lệ → tạo `payment_order (OUT, CARD_POS, FUNDS_HELD)` + `ledger.holds (CARD_POS_AUTH, ACTIVE, expires_at = NOW() + '5m')`, tăng `held_balance += amount`.
* **Visa POS Pha 2 (`Capture` / `Void`):** `Capture` chuyển `hold → CAPTURED`, trừ `held_balance` & `ledger_balance`, ghi `DEBIT CASA` / `CREDIT SYS_CARD_{shard}` + Outbox. `Void` / Expiry Worker chuyển `hold → RELEASED/EXPIRED`, nhả `held_balance` và hoàn `daily_usage(order.usage_date)`.

### 9.5. Sổ Tiết kiệm Có kỳ hạn (`SAVING_OPEN` & `SAVING_SETTLE` — Chuẩn Kế toán Ngân hàng)
* **Biểu lãi suất niêm yết (`annual_rate_bps`):** 1 tháng `4.50%` (`450`), 3 tháng `5.00%` (`500`), 6 tháng `5.50%` (`550`), 12 tháng `6.20%` (`620`); lãi rút trước hạn không kỳ hạn `0.10%/năm` (`10 bps`).
* **Mở Sổ tiết kiệm (`OPEN_SAVING` — 1 Pha ACID):**
  1. Xác thực PIN qua gRPC `identity-service`.
  2. Mở ACID TX: khóa CASA (`FOR UPDATE`), kiểm tra `available_balance >= principal` (tối thiểu `1.000.000đ`).
  3. Tạo tài khoản `ledger.accounts` mới (`account_type = 'SAVING'`, `ledger_balance = 0`).
  4. Ghi `journal_entries (SAVING_OPEN)` + 2 postings: `DEBIT CASA (-principal)` / `CREDIT SAVING (+principal)`, cập nhật số dư 2 tài khoản.
  5. Ghi `products.saving_books` (`opened_date = vn_today`, `maturity_date = vn_today + term_months`, `status = 'ACTIVE'`) + Outbox (`rail_type = 'SAVING_OPEN'`) → `COMMIT`.
* **Tất toán Sổ tiết kiệm (`SETTLE_SAVING` — 1 Pha ACID, Bút toán 3 Chân):**
  1. Xác thực PIN qua gRPC `identity-service`.
  2. Mở ACID TX: khóa `products.saving_books` (`FOR UPDATE`), assert `status = 'ACTIVE'`.
  3. Chọn shard chi phí lãi `shard = hash(book.id) % 16` (`SYSTEM_INTEREST_EXPENSE`), sau đó khóa 3 tài khoản `(source_casa_id, saving_account_id, interest_expense_shard_id)` theo thứ tự `account_id ASC` (`FOR UPDATE`).
  4. Tính ngày tất toán `effective_date`: mặc định là ngày VN hiện tại; nếu bật cờ môi trường `app.demo.allow-time-travel=true`, cho phép nhận `simulate_date` từ nút **Tua ngày đáo hạn** trên UI để demo cả kịch bản rút trước hạn lẫn đúng hạn.
  5. Tính lãi bằng `BigInteger` (làm tròn xuống đồng VNĐ, không dùng số thực):
     $$\text{interest\_vnd} = \left\lfloor \frac{\text{principal} \times \text{rate\_bps} \times \text{days}}{10000 \times 365} \right\rfloor$$
     * **Đúng hạn (`effective_date >= maturity_date`):** `status = 'SETTLED'`, `rate_bps = annual_rate_bps`, `days = maturity_date - opened_date`.
     * **Trước hạn (`effective_date < maturity_date`):** `status = 'EARLY_SETTLED'`, `rate_bps = early_rate_bps (10)`, `days = max(0, effective_date - opened_date)`.
  6. Ghi `journal_entries (SAVING_SETTLE)` + **Bút toán 3 chân** (hoặc 2 chân nếu rút cùng ngày nên `interest_vnd == 0` để luôn thỏa `chk_posting_sign`):
     * `DEBIT SAVING`: `-principal` (chuyển tài khoản `SAVING` về `ledger_balance = 0`, `status = 'CLOSED'`).
     * `DEBIT SYSTEM_INTEREST_EXPENSE_{shard}`: `-interest_vnd` *(chỉ ghi khi `interest_vnd > 0`)*.
     * `CREDIT CASA`: `+(principal + interest_vnd)`.
  7. Cập nhật `products.saving_books` (`status`, `actual_interest_vnd`, `settled_date`, `settle_journal_id`) + Outbox (`rail_type = 'SAVING_SETTLE'`, kèm `interest_vnd`) → `COMMIT`.

---

## 10. Hợp đồng Giao tiếp: gRPC (`.proto`) & Event Schema

### 10.1. `contracts/proto/banking/v2/internal.proto`

```protobuf
syntax = "proto3";
package banking.v2;

option go_package = "banking/gen/banking/v2;bankingv2";
option java_multiple_files = true;
option java_package = "com.nexus.core.gen.v2";

// ==================== 1. IDENTITY SERVICE (Go) ====================
service IdentityInternalService {
  rpc VerifyTransactionPin (VerifyPinRequest) returns (VerifyPinResponse);
  rpc SearchBeneficiaries (SearchBeneficiaryRequest) returns (SearchBeneficiaryResponse);
}

message VerifyPinRequest {
  string user_id = 1;
  string raw_pin = 2;
}
message VerifyPinResponse {
  bool valid = 1;
  int32 remaining_attempts = 2;
  string lock_until = 3;
}

message SearchBeneficiaryRequest {
  string user_id = 1;
  string keyword = 2;
}
message BeneficiaryItem {
  string alias_name = 1;
  string full_name = 2;
  string bank_code = 3;
  string target_account_number = 4;
}
message SearchBeneficiaryResponse {
  repeated BeneficiaryItem items = 1;
}

// ==================== 2. BANK CORE SERVICE (Java) ====================
service BankCoreInternalService {
  rpc ProvisionUserAccount (ProvisionAccountRequest) returns (ProvisionAccountResponse);
  rpc GetAccountOverview (AccountOverviewRequest) returns (AccountOverviewResponse);
  rpc LookupRecipientAccount (LookupAccountRequest) returns (LookupAccountResponse);
  rpc ListVirtualCards (ListVirtualCardsRequest) returns (ListVirtualCardsResponse);
  rpc ListSavingBooks (ListSavingBooksRequest) returns (ListSavingBooksResponse);
  rpc CreateTransferDraft (TransferDraftRequest) returns (DraftActionResponse);
  rpc CreateSavingDraft (SavingDraftRequest) returns (DraftActionResponse);
  rpc ToggleVirtualCardDraft (CardStatusDraftRequest) returns (DraftActionResponse);
  rpc UpdateCardLimitDraft (CardLimitDraftRequest) returns (DraftActionResponse);
}

message ProvisionAccountRequest {
  string user_id = 1;
  string full_name = 2;
}
message ProvisionAccountResponse {
  string account_id = 1;
  string account_number = 2;
  bool already_existed = 3;
}

message AccountOverviewRequest {
  string user_id = 1;
}
message AccountOverviewResponse {
  string account_id = 1;
  string account_number = 2;
  string holder_name = 3;
  int64 ledger_balance_vnd = 4;
  int64 held_balance_vnd = 5;
  int64 available_balance_vnd = 6;
  int64 total_saving_balance_vnd = 7;
  int64 daily_limit_remaining_vnd = 8;
}

message LookupAccountRequest {
  string bank_code = 1;
  string account_number = 2;
}
message LookupAccountResponse {
  bool found = 1;
  string bank_code = 2;
  string account_number = 3;
  string account_holder_name = 4;
}

message ListVirtualCardsRequest {
  string user_id = 1;
}
message VirtualCardItem {
  string card_id = 1;
  string masked_pan = 2;
  int64 per_tx_limit_vnd = 3;
  string status = 4;
}
message ListVirtualCardsResponse {
  repeated VirtualCardItem items = 1;
}

message ListSavingBooksRequest {
  string user_id = 1;
}
message SavingBookItem {
  string book_id = 1;
  string book_number = 2;
  int64 principal_amount_vnd = 3;
  int32 term_months = 4;
  int32 annual_rate_bps = 5;
  string maturity_date = 6;
  string status = 7;
}
message ListSavingBooksResponse {
  repeated SavingBookItem items = 1;
}

message TransferDraftRequest {
  string user_id = 1;
  string target_bank_code = 2;
  string to_account_number = 3;
  int64 amount_vnd = 4;
  string note = 5;
}

message SavingDraftRequest {
  string user_id = 1;
  int64 principal_amount_vnd = 2;
  int32 term_months = 3; // 1 | 3 | 6 | 12
}

message CardStatusDraftRequest {
  string user_id = 1;
  string card_id = 2;
  string target_status = 3;
}

message CardLimitDraftRequest {
  string user_id = 1;
  string card_id = 2;
  int64 new_per_tx_limit_vnd = 3;
}

message DraftActionResponse {
  string action_id = 1;
  string action_type = 2;
  string recipient_name = 3;
  string target_bank_code = 4;
  int64 amount_vnd = 5;
  int64 fee_vnd = 6;
  string expires_at = 7;
}

// ==================== 3. TRANSACTION OPS SERVICE (Go) ====================
service TransactionInsightInternalService {
  rpc GetCashflowSummary (CashflowRequest) returns (CashflowResponse);
  rpc SearchTransactions (TxSearchRequest) returns (TxSearchResponse);
}

message CashflowRequest {
  string user_id = 1;
  string from_date = 2;
  string to_date = 3;
}
message CategoryBreakdown {
  string category = 1;
  int64 total_spent_vnd = 2;
}
message CashflowResponse {
  int64 total_income_vnd = 1;
  int64 total_expense_vnd = 2;
  repeated CategoryBreakdown breakdown = 3;
}

message TxSearchRequest {
  string user_id = 1;
  string keyword = 2;
  string category = 3;
  int32 limit = 4;
}
message TxItem {
  string tx_id = 1;
  int64 amount_vnd = 2;
  int64 fee_vnd = 3;
  int64 interest_vnd = 4;
  string direction = 5;
  string rail_type = 6;
  string counterparty_bank = 7;
  string counterparty_name = 8;
  string category = 9;
  string note = 10;
  string created_at = 11;
}
message TxSearchResponse {
  repeated TxItem items = 1;
}
```

### 10.2. Event Schema (`LedgerTransactionCompleted`)

```json
{
  "schema_version": "2.7",
  "event_id": "evt_0195a8f2-7b3c-7000-8000-112233445566",
  "event_type": "LedgerTransactionCompleted",
  "occurred_at": "2026-12-14T11:30:00+07:00",
  "initiated_by": "AI_COPILOT",
  "data": {
    "journal_id": "jrn_889900",
    "payment_order_id": "ord_556677",
    "saving_book_id": null,
    "hold_id": "hld_334455",
    "rail_type": "NAPAS_247",
    "amount_vnd": 12000000,
    "fee_vnd": 2200,
    "interest_vnd": 0,
    "currency": "VND",
    "note": "Dat coc tien thue nha",
    "sender": {
      "user_id": "usr_01",
      "account_number": "1900888811",
      "balance_after_vnd": 7997800
    },
    "recipient": {
      "user_id": null,
      "bank_code": "VCB",
      "account_number": "0071000888999",
      "account_name": "TRAN VAN B",
      "balance_after_vnd": null
    }
  }
}
```

---

## 11. Kiến trúc AI Banking Copilot & Bảo mật Zero-Trust

### 11.1. Phân quyền Tools

| Nhóm Tool | Danh sách Tools | Đích gRPC | Chính sách Thực thi |
| :--- | :--- | :--- | :--- |
| **Read & Inquiry** | `get_account_overview`, `lookup_recipient_account`, `search_beneficiaries`, `list_virtual_cards`, `list_saving_books`, `get_cashflow_summary`, `search_transactions` | `bank-core`, `identity`, `transaction-ops` | Tự động chạy để thu thập ngữ cảnh tài chính (CASA, sổ tiết kiệm, thẻ, chi tiêu, tên người nhận). |
| **Financial Action (HITL)** | `create_transfer_draft`, `create_saving_draft`, `toggle_virtual_card_draft`, `update_card_limit_draft` | `bank-core` | Chỉ tạo bản nháp trong `payment.pending_actions` (`PENDING_PIN`, TTL 5 phút). Không bao giờ tự dịch chuyển tiền hay mở sổ/khóa thẻ. |

### 11.2. Bốn Chốt chặn An toàn Thực tế
1. **Khóa cứng `user_id` ở tầng Middleware:** Không tool schema nào của LLM chứa `user_id`. `agent-copilot-service` lấy `user_id` từ `x-user-id` đã qua Gateway (+ xác thực `x-internal-token`) lưu vào `ContextVar`.
2. **Data Minimization & Log Redaction:** Core gRPC chỉ trả `masked_pan`, không lộ full PAN, CVV hay PIN; Log Redaction Filter che JWT/PIN/số thẻ trước khi ghi log.
3. **Trusted Approval Sheet (`IonModal`):** AI chỉ stream mảng `action_ids`. Angular gọi trực tiếp `GET /api/v1/payments/actions?ids=...` về `bank-core-service` lấy `display_summary` gốc (tên người nhận, phí, kỳ hạn & lãi suất sổ tiết kiệm) để hiển thị.
4. **Out-of-Band PIN & Partial Success:** Angular sinh 1 `Idempotency-Key` cho phiên duyệt, gửi PIN thẳng về `POST /api/v1/payments/actions/confirm`. Core kiểm tra Idempotency → gọi `VerifyTransactionPin` (xóa key nếu sai PIN) → khóa & chuyển tất cả actions sang `EXECUTING` trước mọi I/O mạng → thực thi độc lập từng lệnh và trả mảng `results`.

---

## 12. Luồng Nghiệp vụ End-to-End (Mermaid Sequence)

> **Người dùng chat:** *"Tháng này tôi chi ăn uống bao nhiêu? Nếu dưới 5 triệu thì chuyển 12 triệu sang Vietcombank 0071000888999 đặt cọc nhà, rồi trích 3 triệu mở sổ tiết kiệm 6 tháng giúp tôi."*

```mermaid
sequenceDiagram
    autonumber
    actor User as Khách hàng
    participant UI as Angular 19 + Ionic 8
    participant AI as agent-copilot-service (Python)
    participant TX as transaction-ops-service (Go)
    participant CORE as bank-core-service (Java)
    participant SIM as Napas 24/7 Simulator (Go)
    participant ID as identity-service (Go)

    User->>UI: Gửi yêu cầu bằng ngôn ngữ tự nhiên
    UI->>AI: POST /api/copilot/chat (JWT + Prompt) [SSE]

    AI->>TX: gRPC GetCashflowSummary(user_id, this_month)
    TX-->>AI: FOOD = 2.400.000đ (dưới 5tr)
    AI->>CORE: gRPC GetAccountOverview(user_id)
    CORE-->>AI: Available CASA = 20.000.000đ
    AI->>CORE: gRPC LookupRecipientAccount(VCB, 0071000888999)
    CORE->>SIM: HTTP POST /napas/v1/inquiry
    SIM-->>CORE: TRAN VAN B
    CORE-->>AI: Found TRAN VAN B

    Note over AI: 20tr - 12.002.200đ = 7.997.800đ -> Đủ mở thêm sổ tiết kiệm 3tr (6 tháng, 5.5%/năm)

    AI->>CORE: gRPC CreateTransferDraft(VCB, 0071000888999, 12.000.000đ)
    CORE-->>AI: action_1 (amount=12tr, fee=2.200đ, PENDING_PIN)
    AI->>CORE: gRPC CreateSavingDraft(3.000.000đ, term=6M)
    CORE-->>AI: action_2 (rate=5.5%, PENDING_PIN)

    AI-->>UI: SSE Stream phân tích + [action_1, action_2]

    Note over UI,CORE: Chống Prompt Injection — Angular tự fetch chi tiết gốc từ Core & sinh 1 Idempotency-Key
    UI->>CORE: GET /api/v1/payments/actions?ids=action_1,action_2
    CORE-->>UI: display_summary gốc (Chuyển VCB TRAN VAN B 12tr + 2.200đ phí & Mở sổ TK 3tr kỳ hạn 6T 5.5%)
    UI-->>User: Mở IonModal Trusted Approval Sheet + Bàn phím PIN 6 số

    User->>UI: Nhập PIN & Bấm Xác nhận
    UI->>CORE: POST /api/v1/payments/actions/confirm (PIN, [action_1, action_2], Idempotency-Key)

    Note over CORE: 1. Insert idempotency_keys (IN_PROGRESS, hash loại trừ PIN)
    CORE->>ID: gRPC VerifyTransactionPin(user_id, PIN)
    ID-->>CORE: Valid = true (nếu false: xóa idempotency_keys rồi trả 401)

    Note over CORE: 2. Lock & chuyển [action_1, action_2]: PENDING_PIN -> EXECUTING (trước I/O mạng)

    Note over CORE: 3. Chạy action_1 — Napas Pha 1 (TX 1): tạo ledger.holds, held_balance += 12.002.200đ -> COMMIT
    CORE->>SIM: HTTP POST /napas/v1/transfers (client_ref=order_1)
    SIM-->>CORE: 200 OK (trace=NPS_9988)
    Note over CORE: Napas Pha 2 (TX 2 - finalizeNapasOrder): Capture hold, ghi bút toán 3 chân (CASA / SYS_NAPAS_XX / SYS_FEE_XX) -> COMMIT

    Note over CORE: 4. Chạy action_2 (TX 3 độc lập): Tạo TK SAVING + saving_books + bút toán DEBIT CASA / CREDIT SAVING 3tr -> COMMIT

    Note over CORE: 5. Lưu kết quả từng lệnh vào idempotency_keys (COMPLETED)
    CORE-->>UI: 200 OK (results: action_1 SETTLED, action_2 EXECUTED)
    CORE--)TX: Outbox -> Redis Streams (2x LedgerTransactionCompleted)
    TX--)UI: WebSocket Push cập nhật Angular Signal CASA & Tổng Sổ Tiết kiệm
```

---

## 13. Ma trận Chịu lỗi, Phân công Nhân sự & Lộ trình 4 Sprints

### 13.1. Ma trận Chịu lỗi (Resilience Matrix)

| Rủi ro / Tình huống lỗi | Cơ chế Bảo vệ trong Hệ thống |
| :--- | :--- |
| **100 lệnh rút tiền / quẹt thẻ / mở sổ đồng thời** | `SELECT ... FOR UPDATE` trên `ledger.accounts` + `CHECK (ledger_balance >= held_balance AND held_balance >= 0)` cho cả `CASA` và `SAVING`. |
| **Chuyển khoản chéo hoặc Tất toán sổ song song chuyển khoản (Deadlock)** | **Deterministic Lock Ordering:** Mọi TX khóa nhiều hơn 1 tài khoản (gồm cả `CASA`, `SAVING`, và shard hệ thống) đều sắp xếp `account_id ASC` trước khi lock. |
| **Nghẽn cổ chai (Hot-Row Contention) trên tài khoản hệ thống** | Chia **16 shards (`0..15`)** cho `SYSTEM_NAPAS_CLEARING`, `SYSTEM_CARD_CLEARING`, `SYSTEM_FEE_REVENUE`, `SYSTEM_INTEREST_EXPENSE`; mỗi sổ tiết kiệm có 1 dòng `SAVING` riêng. |
| **Bấm đúp / Retry mạng / Nhập sai PIN lần 1** | Angular giữ cố định 1 `Idempotency-Key` theo phiên thao tác; Core băm `request_hash` loại trừ `raw_pin`, check trước `VerifyTransactionPin`, xóa key nếu sai PIN. |
| **Napas Timeout `504` hoặc Webhook về trước HTTP Response** | `UNKNOWN_RECON` giữ nguyên `ledger.holds (ACTIVE)`; HTTP handler, Webhook và Recon Worker gọi chung `finalizeNapasOrder` khóa `payment_orders` + `ledger.holds`. |
| **Tất toán 1 sổ tiết kiệm 2 lần đồng thời hoặc rút trong ngày (`interest = 0`)** | `SELECT ... FOR UPDATE` trên `products.saving_books` kiểm tra `status = 'ACTIVE'`, `UNIQUE (reference_type, reference_id)` trên `journal_entries`, và bỏ chân `SYSTEM_INTEREST_EXPENSE` khi `interest_vnd = 0`. |
| **Hủy Napas/POS vắt qua 00:00 làm sai hạn mức** | Hoàn `risk.daily_usage` theo đúng `payment_orders.usage_date` lưu theo giờ VN lúc tạo lệnh. |
| **Prompt Injection lừa AI hiển thị sai số tiền trên Card** | Angular bỏ qua text LLM, gọi thẳng `GET /api/v1/payments/actions` lấy `display_summary` gốc từ Core. |
| **Lộ JWT qua WS URL hoặc giả mạo `x-user-id` nội bộ** | WS dùng One-Time Ticket (`POST /api/v1/ws-ticket`, TTL 30s); mọi REST & gRPC nội bộ bắt buộc có `x-internal-token`. |
| **Sửa/xóa bút toán, ghi lệch, hoặc chèn thêm dòng vào chứng từ cũ** | Trigger cấm `UPDATE/DELETE` trên `journal_entries` & `ledger_postings`; trigger `created_xid = pg_current_xact_id()`; `DEFERRABLE` trigger kiểm tra $\text{count} \ge 2$ và $\sum \text{amount} = 0$ khi `COMMIT`. |

### 13.2. Phân công Nhân sự Cân tải (Team 3 Người)

| Thành viên | Phụ trách Backend / AI | Phụ trách Frontend (`apps/web-mobile`) |
| :--- | :--- | :--- |
| **Member 1 — Core Banking Engineer** | `bank-core-service` (Java 21): 4 schemas, 4×16 shards, `ProvisionUserAccount`, Internal 1 pha, Napas 2 pha + phí 3 chân, Thẻ ảo Visa POS 2 pha, **Sổ tiết kiệm (Mở/Tất toán 3 chân + Simulate Maturity)**, **GL Trial Balance API**, 3 Workers. | Ghép API cho **`transfers/`**, **`cards/`**, **`savings/`** và màn hình **`gl-audit/`** (Trial Balance). |
| **Member 2 — Platform & Event Engineer** | `go-platform` (Go 1.23): `api-gateway`, `identity-service` (JWT, Argon2id PIN, gọi `ProvisionUserAccount`), `transaction-ops-service` (Streams Consumer, Categorizer, WS Ticket, Audit), `external-simulator`. | Ghép API cho **`auth/`**, **`transactions/`**, và **`simulator/`** (Napas Fault Toggle & POS). |
| **Member 3 — AI Agent & UI Architecture Lead** | `agent-copilot-service` (Python 3.12): LangGraph + Postgres Checkpointer, 11 Async gRPC Tools (gồm Savings & Cards), SSE Streaming, Log Redaction. | Kiến trúc lõi Angular 19 + Ionic 8 + PWA: **`core/`** (Interceptors, Signal Store, WS/SSE), **`layout/`** (Adaptive Split-Pane/Tabs), **`dashboard/`**, **`copilot/`** (Chat + Trusted Approval Sheet + PinPad). *(Stretch Sprint 4: Capacitor `.apk`)*. |

### 13.3. Lộ trình 4 Sprints (8 Tuần) & 4 Màn Nghiệm thu "Chuẩn Ngân hàng"

* **Sprint 1 (Tuần 1–2):** Day-0 Contracts (`buf`, OpenAPI, Docker), Walking Skeleton, DDL toàn bộ 3 DBs + seed `SYSTEM_TREASURY` & 64 shard accounts, Auth JWT + `ProvisionUserAccount` + PIN, Chuyển nội bộ 1 pha + Outbox/WS Ticket + khung Angular 19 / LangGraph.
* **Sprint 2 (Tuần 3–4):** Napas Simulator + Chuyển liên ngân hàng Napas 24/7 2 pha (phí 3 chân + `UNKNOWN_RECON` + Recon Worker) + CQRS Read Model & WebSocket cập nhật Angular Signals.
* **Sprint 3 (Tuần 5–6):** Thẻ ảo Visa POS 2 pha (`Authorize/Capture/Void/Lock`) + **Sổ tiết kiệm có kỳ hạn (`OPEN_SAVING`, `SETTLE_SAVING` 3 chân + Simulate Maturity)** + **GL Trial Balance** + hoàn thiện 11 Tools AI Copilot & Trusted Approval Sheet + PWA.
* **Sprint 4 (Tuần 7–8):** Chạy `k6` concurrency & nghiệm thu 4 kịch bản cốt lõi:
  1. **Napas 24/7 `504 Timeout` → Tự đối soát & Bút toán phí 3 chân:** Gạt lỗi `504` → chuyển `12.000.000đ` (`+2.200đ` phí) sang VCB → `held_balance` giữ `12.002.200đ` (`UNKNOWN_RECON`) → Recon Worker chốt `SETTLED` ghi 3 chân (CASA / Napas Clearing / Fee Revenue).
  2. **Thẻ ảo Visa 2 Pha trên POS Simulator:** `Authorize` giữ tiền → test `Capture` & `Void` → khóa thẻ chặn `403 CARD_LOCKED`.
  3. **Sổ Tiết kiệm Có kỳ hạn & Bảng Cân đối Sổ cái Tổng (GL Trial Balance):** Mở sổ `3.000.000đ` kỳ hạn 6 tháng (`5.5%/năm`) → demo **Tất toán trước hạn** (lãi `0.10%`) và dùng nút **Tua ngày đáo hạn** demo **Tất toán đúng hạn** (lãi `5.5%` trích từ `SYSTEM_INTEREST_EXPENSE` về CASA bằng bút toán 3 chân) → mở tab **General Ledger Trial Balance** chứng minh tổng `CASA + SAVING + Clearing + Fee Revenue - Interest Expense + Treasury == 0`!
  4. **AI Copilot Đa bước (Chi tiêu + Napas + Mở Sổ TK) + `k6` 100 Concurrent Requests:** Thực hiện kịch bản mục 12 qua Trusted Approval Sheet, kiểm thử nhập sai PIN lần 1 rồi nhập đúng lần 2, và chạy `k6` + Ledger Audit Worker chứng minh $\sum \text{ledger\_postings} = 0$ tuyệt đối.
