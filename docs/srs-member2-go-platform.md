# TÀI LIỆU ĐẶC TẢ YÊU CẦU PHẦN MỀM (SRS)
## Phân hệ: Go Platform, Security, Event-Driven CQRS & External Simulator (Member 2)

**Dự án:** Nexus Digital Bank & AI Banking Copilot (`FlyingCat-0202/Digital-Wallet`)  
**Phiên bản SRS:** 1.0 (Khớp Kiến trúc v2.7 • Tương thích Hợp đồng Proto v2.6 trên `main`)  
**Phụ trách:** Member 2 — Platform & Event Engineer (`services/go-platform` + UI `auth/`, `transactions/`, `simulator/`)  
**Ngôn ngữ & Kiến trúc:** Go 1.23 (1 Go Module `services/go-platform`, 4 binaries `cmd/{gateway,identity,txops,simulator}`) • PostgreSQL 16 (`identity_db`, `tx_read_db`) • Redis 7  

---

## MỤC LỤC
1. [Mục tiêu & Phạm vi Phân hệ Member 2](#1-mục-tiêu--phạm-vi-phân-hệ-member-2)
2. [Quy ước Giao tiếp & Đồng bộ với `bank-core` (Member 1)](#2-quy-ước-giao-tiếp--đồng-bộ-với-bank-core-member-1)
3. [Yêu cầu Chức năng — Module 1: `api-gateway` (`:8080`)](#3-yêu-cầu-chức-năng--module-1-api-gateway-8080)
4. [Yêu cầu Chức năng — Module 2: `identity-service` (`:8081` / gRPC `:50051`)](#4-yêu-cầu-chức-năng--module-2-identity-service-8081--grpc-50051)
5. [Yêu cầu Chức năng — Module 3: `transaction-ops-service` (`:8083` / gRPC `:50053`)](#5-yêu-cầu-chức-năng--module-3-transaction-ops-service-8083--grpc-50053)
6. [Yêu cầu Chức năng — Module 4: `external-simulator` (`:8090`)](#6-yêu-cầu-chức-năng--module-4-external-simulator-8090)
7. [Yêu cầu Giao diện Người dùng (Frontend Scope của Member 2)](#7-yêu-cầu-giao-diện-người-dùng-frontend-scope-của-member-2)
8. [Thiết kế Cơ sở Dữ liệu & Redis Keyspace](#8-thiết-kế-cơ-sở-dữ-liệu--redis-keyspace)
9. [Yêu cầu Phi chức năng & Bảo mật (NFR)](#9-yêu-cầu-phi-chức-năng--bảo-mật-nfr)
10. [Lộ trình Triển khai & Tiêu chí Nghiệm thu theo Sprint](#10-lộ-trình-triển-khai--tiêu-chí-nghiệm-thu-theo-sprint)

---

## 1. Mục tiêu & Phạm vi Phân hệ Member 2

Member 2 xây dựng toàn bộ **tầng nền tảng biên (Edge), định danh & bảo mật hai lớp (IAM + Step-up PIN), đọc dữ liệu CQRS + thông báo thời gian thực (WebSocket)** và **mô phỏng hệ thống bên ngoài (Napas 24/7 Switch & Máy POS Visa)** cho Ngân hàng số Nexus.

### 1.1. Danh sách 4 Binary trong `services/go-platform`
| Binary | Cổng HTTP | Cổng gRPC | Cơ sở dữ liệu / Hạ tầng | Vai trò cốt lõi |
| :--- | :--- | :--- | :--- | :--- |
| **`cmd/gateway`** | `:8080` | — | Redis 7 | Edge Reverse Proxy, JWT Auth, Chống giả mạo Header nội bộ, Rate Limiting, Proxy WebSocket & SSE. |
| **`cmd/identity`** | `:8081` | `:50051` | PostgreSQL (`identity_db`), Redis 7 | Đăng ký/Đăng nhập JWT, Refresh Token rotation, Step-up PIN 6 số (`Argon2id` + khóa 5 lần sai), CIF & Danh bạ thụ hưởng, gọi `ProvisionUserAccount` sang `bank-core`. |
| **`cmd/txops`** | `:8083` | `:50053` | PostgreSQL (`tx_read_db`), Redis 7 | Consumer Group đọc Redis Streams, khử trùng sự kiện (`processed_events`), phân loại chi tiêu rule-based, truy vấn sao kê/dòng tiền, WebSocket One-Time Ticket, Audit Log. |
| **`cmd/simulator`** | `:8090` | — | In-memory (thread-safe) | Giả lập Napas 24/7 (Account Inquiry, Transfer + Fault Toggle `200/422/504`, truy vấn Recon `by-ref/{order_id}`, bắn Inbound Webhook) và Visa POS (Authorize/Capture/Void Webhook có ký HMAC-SHA256). |

### 1.2. Ngoài phạm vi Member 2 (Out of Scope)
* Không viết logic hạch toán sổ cái kép, khóa dòng số dư, hay quản lý `ledger.holds` (thuộc `services/bank-core` — Member 1).
* Không tự dựng OAuth2 server / social login.
* Không dùng ML/LLM cho phân loại chi tiêu (chỉ dùng Rule-based tất định).
* Không sửa `contracts/proto/banking/v2/internal.proto` đơn phương khi chưa thống nhất với Member 1 & Member 3.

---

## 2. Quy ước Giao tiếp & Đồng bộ với `bank-core` (Member 1)

Mọi dịch vụ trong `go-platform` bắt buộc khớp 100% quy ước đã triển khai tại `services/bank-core`:

* **Headers nội bộ & gRPC Metadata:**
  * `x-request-id`: UUIDv4 truy vết xuyên suốt mọi tầng. Nếu client không gửi, Gateway tự sinh.
  * `x-user-id`: UUID của khách hàng do Gateway trích xuất từ JWT hợp lệ. **Gateway bắt buộc xóa mọi header `x-user-id` và `x-internal-token` từ client ngoài gửi vào** trước khi chèn giá trị tin cậy.
  * `x-internal-token`: Bí mật nội bộ (`INTERNAL_AUTH_TOKEN`), so sánh constant-time (`subtle.ConstantTimeCompare`), bắt buộc trên **cả HTTP REST nội bộ lẫn gRPC** (chỉ bỏ qua `/healthz`, `/actuator/*`, `/webhooks/*`).
* **Định dạng Lỗi JSON Thống nhất:**
  ```json
  {
    "error_code": "UNAUTHORIZED",
    "message": "Invalid or missing internal auth token",
    "request_id": "550e8400-e29b-41d4-a716-446655440000"
  }
  ```
* **Bộ Mã lỗi Chuẩn (Canonical Error Codes):** `UNAUTHORIZED`, `VALIDATION_ERROR`, `RATE_LIMIT_EXCEEDED`, `PIN_INVALID`, `PIN_LOCKED`, `PIN_NOT_SET`, `EMAIL_ALREADY_EXISTS`, `PHONE_ALREADY_EXISTS`, `INVALID_CREDENTIALS`, `TOKEN_EXPIRED`, `TOKEN_REVOKED`, `BENEFICIARY_NOT_FOUND`, `WS_TICKET_INVALID`, `INTERNAL_ERROR`.
* **Quy ước Tiền tệ & Thời gian:** Tiền nguyên `int64` (VNĐ); thời gian ISO-8601 UTC (`time.RFC3339`); múi giờ nghiệp vụ báo cáo `Asia/Ho_Chi_Minh`.

---

## 3. Yêu cầu Chức năng — Module 1: `api-gateway` (`:8080`)

### FR-GW-01: Định tuyến Reverse Proxy & Hỗ trợ Streaming
Gateway định tuyến toàn bộ lưu lượng vào cụm microservices theo bảng sau:

| Tiền tố Đường dẫn | Dịch vụ Đích | Yêu cầu JWT tại Gateway | Ghi chú kỹ thuật |
| :--- | :--- | :--- | :--- |
| `GET /healthz`, `GET /api/v1/gateway/ping` | Nội bộ Gateway | Không | Kiểm tra sống & Walking Skeleton. |
| `/api/v1/auth/*` | `identity-service` (`:8081`) | Không (trừ `/auth/logout`, `/auth/pin`) | Đăng ký, đăng nhập, refresh token. |
| `/api/v1/identity/*`, `/api/v1/beneficiaries/*` | `identity-service` (`:8081`) | Có | Quản lý hồ sơ CIF & danh bạ. |
| `/api/v1/core/*`, `/api/v1/accounts/*`, `/api/v1/transfers/*`, `/api/v1/payments/*`, `/api/v1/cards/*`, `/api/v1/savings/*`, `/api/v1/admin/ledger/*` | `bank-core-service` (`:8082`) | Có | Luồng tài chính & Sổ cái Tổng. |
| `/webhooks/*` | `bank-core-service` (`:8082`) | Không | Xác thực bằng HMAC-SHA256 tại Core. |
| `/api/v1/txops/*`, `/api/v1/transactions/*`, `POST /api/v1/ws-ticket` | `transaction-ops-service` (`:8083`) | Có | Sao kê, dòng tiền & cấp WS Ticket. |
| `GET /ws` | `transaction-ops-service` (`:8083`) | Không (dùng `?ticket=`) | WebSocket Upgrade proxy. |
| `/api/copilot/*` | `agent-copilot-service` (`:8084`) | Có | SSE Streaming (`FlushInterval = -1`, tắt buffer). |
| `/api/v1/simulator/*` | `external-simulator` (`:8090`) | Không (môi trường dev/demo) | Bảng điều khiển giả lập Napas & POS. |

### FR-GW-02: Xác thực JWT & Chống Giả mạo Header (Anti-Spoofing)
1. Với mọi request đi vào Gateway: xóa ngay `x-user-id` và `x-internal-token` nếu tồn tại từ client bên ngoài.
2. Sinh mới `x-request-id` (UUIDv4) nếu client chưa gửi; phản hồi lại header `x-request-id` trong HTTP Response.
3. Với route yêu cầu JWT: kiểm tra `Authorization: Bearer <token>`, xác thực chữ ký HS256 & thời hạn `exp`. Nếu hợp lệ, chèn `x-user-id: <sub_uuid>`. Nếu lỗi, trả `401 UNAUTHORIZED`.
4. Luôn chèn `x-internal-token: <INTERNAL_AUTH_TOKEN>` trước khi chuyển tiếp xuống backend service (trừ `/webhooks/*` đi thẳng với chữ ký HMAC gốc).

### FR-GW-03: Rate Limiting (Redis Sliding Window)
* Giới hạn lưu lượng theo IP (đối với endpoint public như `/api/v1/auth/login`: tối đa 20 req/phút/IP) và theo `user_id` (đối với API sau đăng nhập: mặc định 120 req/phút/user).
* Vượt ngưỡng trả `429 Too Many Requests` kèm mã lỗi `RATE_LIMIT_EXCEEDED` và header `Retry-After`.
* *(Day-0 dùng in-memory fallback khi không cấu hình Redis; Sprint 1 chuyển sang Redis Sliding Window Lua script).*

---

## 4. Yêu cầu Chức năng — Module 2: `identity-service` (`:8081` / gRPC `:50051`)

### FR-ID-01: Đăng ký Tài khoản & Đồng bộ Khởi tạo CASA
* **Endpoint:** `POST /api/v1/auth/register`
* **Input:** `email`, `phone`, `password` (≥ 8 ký tự), `full_name`.
* **Xử lý:**
  1. Kiểm tra trùng `email` (`409 EMAIL_ALREADY_EXISTS`) hoặc `phone` (`409 PHONE_ALREADY_EXISTS`).
  2. Băm mật khẩu bằng `Argon2id` (salt ngẫu nhiên 16 bytes, `time=1`, `memory=64MB`, `threads=4`, `keyLen=32`).
  3. Lưu bản ghi vào `identity_db.users` với `status = 'ACTIVE'`, `kyc_status = 'VERIFIED'`.
  4. Gọi gRPC `BankCoreInternalService.ProvisionUserAccount(user_id, full_name)` sang `bank-core-service` (`:50052`) kèm `x-internal-token` & `x-request-id`. *(Nếu `bank-core` tạm thời lỗi kết nối, ghi log cảnh báo và thực hiện gọi bù idempotent ở lần đăng nhập đầu tiên).*
* **Output:** `201 Created` trả `user_id`, `account_number`, `access_token`, `refresh_token`.

### FR-ID-02: Đăng nhập, Xoay vòng Refresh Token & Đăng xuất
* **`POST /api/v1/auth/login`:** Xác thực `email`/`phone` + `password` (`Argon2id`), cấp `access_token` (JWT HS256 TTL 15 phút, claims: `sub`, `email`, `iat`, `exp`, `jti`) và `refresh_token` ngẫu nhiên 32 bytes (lưu SHA-256 hex vào `refresh_tokens`, TTL 7 ngày).
* **`POST /api/v1/auth/refresh`:** Kiểm tra hash trong `refresh_tokens` chưa hết hạn và `revoked_at IS NULL` → đánh dấu `revoked_at = NOW()` cho token cũ và phát cặp Access/Refresh token mới (**Refresh Token Rotation**). Nếu phát hiện token đã bị thu hồi được tái sử dụng, thu hồi toàn bộ refresh tokens đang hoạt động của user đó.
* **`POST /api/v1/auth/logout`:** Thu hồi refresh token hiện tại.

### FR-ID-03: Quản lý & Xác thực Mã PIN Giao dịch (Step-up PIN)
* **`POST /api/v1/auth/pin` (yêu cầu JWT):** Thiết lập mã PIN 6 chữ số (`^[0-9]{6}$`), băm độc lập bằng `Argon2id` và lưu vào `users.pin_hash`. Nếu đã có PIN, bắt buộc truyền `current_pin` hợp lệ để đổi PIN.
* **gRPC `IdentityInternalService.VerifyTransactionPin(user_id, raw_pin)`:**
  1. Kiểm tra khóa Redis `pin_lock:{user_id}`. Nếu đang bị khóa → trả `valid = false, remaining_attempts = 0, lock_until = <RFC3339>`.
  2. Lấy `pin_hash` của user. Nếu chưa thiết lập PIN → trả `FAILED_PRECONDITION` (`PIN_NOT_SET`).
  3. So sánh `Argon2id` với `raw_pin`:
     * **Đúng:** Xóa key `pin_fail:{user_id}` trên Redis → trả `valid = true, remaining_attempts = 5`.
     * **Sai:** Tăng `INCR pin_fail:{user_id}` (TTL 15 phút). Nếu số lần sai `>= 5` → set `pin_lock:{user_id}` với TTL 15 phút và trả `valid = false, remaining_attempts = 0, lock_until`. Ngược lại trả `remaining_attempts = 5 - fails`.

### FR-ID-04: Quản lý Hồ sơ CIF & Danh bạ Thụ hưởng (`Beneficiaries`)
* **`GET /api/v1/identity/me`:** Trả hồ sơ CIF (`id`, `email`, `phone`, `full_name`, `kyc_status`, `has_pin`).
* **`GET / POST / DELETE /api/v1/beneficiaries`:** Thêm/xem/xóa người nhận đã lưu (`alias_name`, `full_name`, `bank_code`: `INTERNAL` hoặc `VCB`/`TCB`/`MB`, `target_account_number`). Chống trùng bằng `UNIQUE (user_id, bank_code, target_account_number)`.
* **gRPC `IdentityInternalService.SearchBeneficiaries(user_id, keyword)`:** Tìm kiếm gần đúng (case-insensitive `ILIKE`) trên `alias_name` và `full_name` để phục vụ AI Copilot.

---

## 5. Yêu cầu Chức năng — Module 3: `transaction-ops-service` (`:8083` / gRPC `:50053`)

### FR-TX-01: Tiêu thụ Sự kiện CQRS từ Redis Streams (Idempotent Consumer)
* Đọc luồng `stream:banking:events` qua Consumer Group `cg:tx-ops` (hỗ trợ `XREADGROUP`, `XACK`, và xử lý pending entries `XAUTOCLAIM` khi khởi động lại).
* Hỗ trợ 3 loại sự kiện theo `contracts/events/ledger_events.schema.json`:
  * `LedgerTransactionCompleted` (bao gồm cả v2.6 `INTERNAL`, `NAPAS_247`, `NAPAS_INBOUND`, `CARD_POS` và sẵn sàng cho v2.7 `SAVING_OPEN`, `SAVING_SETTLE` + `interest_vnd`).
  * `PaymentReversed` (ghi `audit_logs` + bắn WebSocket báo hoàn tiền giữ).
  * `CardAuthHeld` (bắn WebSocket cập nhật tức thì `held_balance` trên Angular Signal).
* **Khử trùng tuyệt đối:** Trong cùng 1 DB Transaction trên `tx_read_db`, thực hiện `INSERT INTO processed_events(event_id) ON CONFLICT DO NOTHING`. Nếu số dòng ảnh hưởng `= 0` → bỏ qua (đã xử lý rồi) và gọi `XACK`.
* Với chuyển khoản `INTERNAL`, sinh **2 dòng** vào `user_transactions`: 1 dòng `direction = 'OUT'` cho người gửi và 1 dòng `direction = 'IN'` cho người nhận (ràng buộc `UNIQUE (journal_id, user_id, direction)`).

### FR-TX-02: Phân loại Giao dịch Tất định (Rule-Based Auto-Categorizer)
Phân loại giao dịch thành 1 trong 7 nhóm chuẩn theo thứ tự ưu tiên cố định:
1. `rail_type IN ('SAVING_OPEN', 'SAVING_SETTLE')` → **`SAVING`**
2. Từ khóa ghi chú thuộc nhóm **Ăn uống** (`cafe`, `coffee`, `com`, `pho`, `bun`, `tra sua`, `an uong`, `food`, `grabfood`, `shopeefood`, `highlands`, `starbucks`, `nha hang`) → **`FOOD`**
3. Từ khóa thuộc nhóm **Nhà cửa** (`tien nha`, `tien tro`, `dat coc`, `thue nha`, `chung cu`, `housing`, `rent`) → **`HOUSING`**
4. Từ khóa thuộc nhóm **Hóa đơn/Tiện ích** (`tien dien`, `tien nuoc`, `internet`, `wifi`, `dien thoai`, `evn`, `vnpt`, `fpt`, `viettel`, `bill`) → **`UTILITIES`**
5. Từ khóa thuộc nhóm **Mua sắm** (`shopee`, `lazada`, `tiki`, `mua sam`, `shopping`, `uniqlo`, `zara`, `sieuthi`, `winmart`, `bach hoa`) → **`SHOPPING`**
6. Mặc định với `CARD_POS` không khớp từ khóa → **`SHOPPING`**; còn lại → **`TRANSFER`**.

### FR-TX-03: REST API Sao kê, Tìm kiếm & gRPC Insight cho AI Copilot
* **`GET /api/v1/transactions`:** Phân trang cursor/offset, lọc theo `from_date`, `to_date`, `category`, `rail_type`, `direction`, `keyword`.
* **`GET /api/v1/transactions/cashflow`:** Tổng hợp `total_income_vnd`, `total_expense_vnd`, và `breakdown` theo từng `category` trong khoảng ngày (tính theo ngày VN `Asia/Ho_Chi_Minh`).
* **gRPC `TransactionInsightInternalService`:**
  * `GetCashflowSummary(user_id, from_date, to_date)` → trả tổng thu/chi + mảng `CategoryBreakdown`.
  * `SearchTransactions(user_id, keyword, category, limit)` → trả tối đa `limit` giao dịch mới nhất (mặc định 20, tối đa 50).

### FR-TX-04: Thông báo Realtime qua WebSocket (One-Time Ticket)
1. **`POST /api/v1/ws-ticket` (có JWT qua Gateway):** Sinh ticket ngẫu nhiên 32 bytes base64url, lưu Redis `SET ws_ticket:{ticket} {user_id} EX 30` → trả `{"ticket": "...", "expires_in_seconds": 30}`.
2. **`GET /ws?ticket=<ticket>`:** Đọc và xóa nguyên tử `GETDEL ws_ticket:{ticket}` trên Redis. Nếu không tồn tại/hết hạn → từ chối `401 WS_TICKET_INVALID`.
3. Đăng ký client vào hub theo `user_id` và subscribe kênh Redis Pub/Sub `pubsub:notify:{user_id}`. Khi có biến động số dư, đẩy JSON frame chứa `event_type`, `amount_vnd`, `direction`, `rail_type`, `balance_after_vnd`, `note`, `occurred_at`.

### FR-TX-05: Nhật ký Kiểm toán (`audit_logs`)
Ghi nhận các sự kiện quan trọng (giao dịch hoàn tất, hủy lệnh Napas, đăng nhập thất bại, khóa PIN, khóa thẻ) vào `tx_read_db.audit_logs` với payload JSONB đã qua `slogredact` (tuyệt đối không lưu PIN/JWT/PAN thô).

---

## 6. Yêu cầu Chức năng — Module 4: `external-simulator` (`:8090`)

### FR-SIM-01: Quản lý Chế độ Tiêm Lỗi (Fault Injection Control)
* **`GET /api/v1/simulator/fault-mode` & `POST /api/v1/simulator/fault-mode`:** Cho phép bật/tắt chế độ giả lập cho Napas Outbound (`200_SUCCESS`, `422_REJECTED`, `504_TIMEOUT`) cùng độ trễ tùy chọn (`delay_ms`, mặc định `0` cho `200/422`, `1500` cho `504`).
* Với chế độ `504_TIMEOUT`: Simulator **vẫn ghi nhận trạng thái cuối ngầm** (`SETTLED` hoặc `REVERSED`, cấu hình được qua `recon_outcome`, mặc định `SETTLED`) để 15 giây sau khi Recon Worker của `bank-core` gọi `GET /napas/v1/transfers/by-ref/{order_id}`, hệ thống tự chốt đúng trạng thái và chứng minh khả năng tự phục hồi.

### FR-SIM-02: Giả lập Cổng Napas 24/7 (Outbound & Inbound)
* **`POST /napas/v1/inquiry`:** Tra cứu tên chủ tài khoản đích từ danh sách tài khoản ngân hàng giả lập (`VCB/0071000888999 -> TRAN VAN B`, `TCB/1903666888999 -> NGUYEN THI C`, `MB/0988777666 -> LE VAN D`, cho phép thêm mới qua API dev).
* **`POST /napas/v1/transfers`:** Nhận `client_ref` (= `payment_order.id`), `bank_code`, `account_number`, `amount_vnd`, `note`. Idempotent theo `client_ref`, sinh `napas_trace_id` (`NPS_...`) và phản hồi theo chế độ Fault Mode hiện tại.
* **`GET /napas/v1/transfers/by-ref/{order_id}`:** Endpoint phục vụ Reconciliation Worker của `bank-core` truy vấn kết quả cuối cùng của lệnh bị `504_TIMEOUT`.
* **`POST /api/v1/simulator/napas/inbound`:** Ký HMAC-SHA256 và bắn Webhook `POST /webhooks/napas/inbound` về Gateway → `bank-core` để giả lập tiền chuyển từ ngân hàng ngoài vào tài khoản CASA của khách.

### FR-SIM-03: Giả lập Máy POS Visa (2 Pha Authorize / Capture / Void)
* **`POST /api/v1/simulator/pos/authorize`:** Ký HMAC-SHA256 và gửi `POST /webhooks/pos/authorize` về `bank-core` (chứa `card_token`, `amount_vnd`, `merchant_name`, `external_trace_id`), lưu `auth_code` trả về.
* **`POST /api/v1/simulator/pos/capture` & `/void`:** Gửi tiếp Webhook `POST /webhooks/pos/capture` hoặc `POST /webhooks/pos/void` cho một giao dịch đã Authorize để kiểm chứng đủ 2 pha giữ tiền → quyết toán / giải tỏa.

### FR-SIM-04: Quy chuẩn Ký Webhook (HMAC-SHA256 + Anti-Replay)
Mọi Webhook bắn từ Simulator sang `bank-core` đều đính kèm 3 headers:
* `X-Webhook-Id`: UUIDv4 duy nhất cho mỗi lần phát sự kiện.
* `X-Timestamp`: Unix timestamp tính theo giây (UTC).
* `X-Signature`: `HMAC-SHA256(WEBHOOK_HMAC_SECRET, "{timestamp}.{webhook_id}.{raw_body}")` mã hóa hex thường.

---

## 7. Yêu cầu Giao diện Người dùng (Frontend Scope của Member 2)

Trong `apps/web-mobile` (Angular 19 + Ionic 8, trên khung Core Shell của Member 3), Member 2 hoàn thiện 3 feature pages:
1. **`features/auth/`:** Màn hình Đăng nhập, Đăng ký (tự tạo CASA qua `ProvisionUserAccount`), và Thiết lập / Đổi mã PIN 6 số.
2. **`features/transactions/`:** Màn hình Sao kê & Lịch sử giao dịch có bộ lọc ngày, danh mục (`FOOD`, `HOUSING`, `SAVING`, ...), kênh (`INTERNAL`, `NAPAS_247`, `CARD_POS`, `SAVING_*`), tìm kiếm từ khóa và hiển thị rõ phí (`fee_vnd`) + lãi (`interest_vnd`).
3. **`features/simulator/`:** Bảng điều khiển Demo trực quan gồm: công tắc chọn Napas Fault Mode (`200 / 422 / 504`), form bắn Napas Inbound nạp tiền từ ngân hàng ngoài, và bảng điều khiển quẹt thẻ POS 2 pha (`Authorize → Capture / Void`).

---

## 8. Thiết kế Cơ sở Dữ liệu & Redis Keyspace

### 8.1. Migrations SQL do Member 2 Sở hữu
* **`services/go-platform/db/identity/migrations/000001_init_identity.sql`** (`identity_db`): các bảng `users`, `refresh_tokens`, `beneficiaries` kèm index cho `user_id` và tìm kiếm danh bạ.
* **`services/go-platform/db/txops/migrations/000001_init_txops.sql`** (`tx_read_db`): các bảng `processed_events`, `user_transactions` (hỗ trợ cả `payment_order_id` lẫn `saving_book_id` và `interest_vnd` cho v2.7), `audit_logs`.

### 8.2. Quy ước Redis Keyspace (`Redis 7`)
| Key / Stream | Kiểu dữ liệu | TTL | Mục đích |
| :--- | :--- | :--- | :--- |
| `rl:ip:{ip}:{route}` / `rl:usr:{user_id}` | ZSET / Counter | 60s | Rate Limiting tại `api-gateway`. |
| `pin_fail:{user_id}` | String (INT) | 15 phút | Đếm số lần nhập sai PIN liên tiếp tại `identity-service`. |
| `pin_lock:{user_id}` | String (RFC3339) | 15 phút | Cờ khóa quyền giao dịch khi sai PIN đủ 5 lần. |
| `ws_ticket:{ticket}` | String (`user_id`) | 30 giây | Vé dùng 1 lần mở kết nối WebSocket (`GETDEL`). |
| `stream:banking:events` | Redis Stream | MaxLen ~100k | Kênh sự kiện Outbox từ `bank-core` sang `transaction-ops`. |
| `pubsub:notify:{user_id}` | Redis Pub/Sub | — | Fanout thông báo realtime tới các phiên WebSocket của user. |

---

## 9. Yêu cầu Phi chức năng & Bảo mật (NFR)

* **Hiệu năng & Tài nguyên:** Mỗi binary Go chạy trong container ≤ 128 MB RAM; độ trễ cộng thêm tại `api-gateway` (P95) < 10ms; xử lý đồng thời ≥ 100 kết nối WebSocket và ≥ 100 concurrent requests trong kịch bản `k6`.
* **Bảo mật Logging (`internal/pkg/slogredact`):** Mọi log JSON (`log/slog`) tự động thay bằng `[REDACTED]` đối với các khóa nhạy cảm (`password`, `pin`, `raw_pin`, `authorization`, `token`, `x-internal-token`, `card_token`, `secret`).
* **So sánh Bí mật an toàn:** Mọi kiểm tra `x-internal-token` và `X-Signature` dùng `crypto/subtle.ConstantTimeCompare` chống timing attack.
* **Graceful Shutdown:** Cả 4 binaries bắt tín hiệu `SIGINT` / `SIGTERM`, đóng HTTP/gRPC server có thời gian chờ 10 giây, hoàn tất `XACK` sự kiện đang xử lý dở trước khi thoát.
* **Khả năng Kiểm thử:** Mọi logic bảo mật (`internalauth`, `jwtauth`, `hmacsign`, `slogredact`), routing (`gateway`), phân loại (`categorizer`), và mô phỏng lỗi (`simulator`) bắt buộc có unit test chạy sạch với `go test -race ./...`.

---

## 10. Lộ trình Triển khai & Tiêu chí Nghiệm thu theo Sprint

| Sprint | Hạng mục Bàn giao của Member 2 | Tiêu chí Nghiệm thu (Definition of Done) |
| :--- | :--- | :--- |
| **Day-0 (PR này)** | Nền móng `services/go-platform` (4 binaries walking skeleton, `internal/pkg`, `sqlc.yaml`, DDL `identity_db` & `tx_read_db`, `categorizer`, Napas mock switch, `Dockerfile`, unit tests + CI). | `go vet ./...` và `go test -race ./...` xanh 100%; `GET /api/v1/{gateway,identity,txops,simulator}/ping` chạy thông; không phá build `bank-core`. |
| **Sprint 1 (Tuần 1–2)** | `identity-service` kết nối PostgreSQL + Redis (Register + gọi gRPC `ProvisionUserAccount`, Login/Refresh rotation, PIN Argon2id + 5-strike lock, Beneficiaries); `api-gateway` Redis Rate-Limiter. | Đăng ký user mới tự sinh CASA trên `bank-core`; sai PIN 5 lần bị khóa đúng 15 phút; Gateway chặn header `x-user-id` giả mạo. |
| **Sprint 2 (Tuần 3–4)** | `transaction-ops-service` Redis Streams Consumer + `user_transactions` + `ws-ticket` + WebSocket Hub; `external-simulator` đủ Napas 24/7 + Inbound Webhook HMAC. | Chuyển tiền nội bộ & Napas 24/7 (`200/422/504`) tự đẩy biến động WebSocket lên UI < 500ms; gửi trùng event vào Stream không sinh 2 dòng sao kê. |
| **Sprint 3 (Tuần 5–6)** | `external-simulator` đủ Visa POS 2 pha (`Authorize/Capture/Void`); gRPC `TransactionInsightInternalService` nối AI Copilot; ghép UI `auth/`, `transactions/`, `simulator/`. | Quẹt POS giữ tiền → Capture/Void khớp sổ cái; AI Copilot truy vấn chi tiêu & danh bạ qua gRPC thành công. |
| **Sprint 4 (Tuần 7–8)** | Hỗ trợ `k6` concurrency test xuyên Gateway, kiểm tra tương thích event `SAVING_OPEN`/`SAVING_SETTLE` v2.7, rà soát Log Redaction. | Chịu tải 100 concurrent requests qua Gateway không leak goroutine, không lộ JWT/PIN trong log container. |
