# AgriConnect — Security, Reliability & Operations Runbook (Phase 25)

## 1. Authentication Security & Password Lifecycle

- **Stateless JWT Auth:** HS256 JWTs signed with a Base64-encoded >=256-bit `APP_JWT_SECRET`, issuer `agriconnect`, default `60`-minute expiration (`APP_JWT_EXPIRATION_MINUTES`).
- **Password Policy & Storage:** BCrypt hashing (`PasswordEncoder`) with `8–72` characters containing at least one letter and one digit (`10–72` for startup admin bootstrap). Unknown-email logins execute a dummy BCrypt check to minimize timing discrepancies.
- **Authenticated Password Change:** `POST /api/me/change-password` (all authenticated roles: `CONSUMER`, `FARMER`, `ADMIN`, rate-limited at `5/min/user`) verifies the current password via BCrypt, prevents reusing the same password, updates `password_hash`, and returns `reauthenticationRecommended: true`.
  - **Known Limitation & Future Option:** Because tokens are stateless (`60`-minute TTL), previously issued JWTs remain accepted until natural expiry (`<= 60` minutes). A future `token_version` column on `users` checked in a lightweight filter or `JwtDecoder` validator can support immediate cross-device token revocation without introducing server-side sessions.
- **Client-Side Stale Token Pruning:** [client.js](file:///d:/AgriConnect/frontend/src/api/client.js) checks JWT `exp` before attaching `Authorization: Bearer ...` and strips expired tokens cleanly before public catalog fetches (`GET /api/products`) while enforcing a `20s` Axios request timeout (`DEFAULT_REQUEST_TIMEOUT_MS = 20000`).

---

## 2. Rate-Limit Configuration & Defaults

Implemented in `InMemoryUserRateLimiter` (thread-safe fixed window, bounded `MAX_TRACKED_KEYS = 4000`, expired-entry eviction, overflow protection, HTTP `429`):

| Endpoint / Scope | Property | Default | Key Scope |
| :--- | :--- | :--- | :--- |
| `POST /api/auth/login` | `APP_AUTH_LOGIN_RATE_LIMIT_PER_MINUTE` | `20` / `60s` | `HttpServletRequest.getRemoteAddr()` |
| `POST /api/auth/register/*` | `APP_AUTH_REGISTER_RATE_LIMIT_PER_MINUTE` | `10` / `60s` | `HttpServletRequest.getRemoteAddr()` |
| Farmer image upload & replace | `APP_IMAGE_UPLOAD_RATE_LIMIT_PER_MINUTE` | `20` / `60s` | Authenticated farmer UUID |
| `POST /api/me/change-password` | `APP_PASSWORD_CHANGE_RATE_LIMIT_PER_MINUTE` | `5` / `60s` | Authenticated user UUID |
| Consumer & Farmer AI assistants | `APP_INTELLIGENCE_AI_RATE_LIMIT_PER_MINUTE` | `30` / `60s` | Authenticated user UUID |

- **Reverse-Proxy Trust:** Unauthenticated endpoints rely on `HttpServletRequest.getRemoteAddr()` with Spring's `server.forward-headers-strategy=framework` in `prod`, never directly trusting raw `X-Forwarded-For` headers supplied by unverified clients.

---

## 3. Frontend Security Headers & Fault Tolerance

- Configured in [vercel.json](file:///d:/AgriConnect/frontend/vercel.json):
  - `Content-Security-Policy`: `default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https:; font-src 'self' data:; connect-src 'self' https://agriconnect-7xzl.onrender.com https://res.cloudinary.com; object-src 'none'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'`
  - `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy: camera=(), microphone=(), geolocation=()`
  - Immutable `Cache-Control: public, max-age=31536000, immutable` on `/assets/*`.
- **ErrorBoundary:** [ErrorBoundary.jsx](file:///d:/AgriConnect/frontend/src/components/ErrorBoundary.jsx) wraps React routes in [App.jsx](file:///d:/AgriConnect/frontend/src/App.jsx), rendering a safe fallback with **Reload Page** / **Back to Marketplace** without exposing internal stack traces.

---

## 4. Health, Readiness & Correlation Logging

- **`GET` / `HEAD /api/health`:** Permitted unauthenticated in `SecurityConfig`; returns `HTTP 200` (`{"status":"UP","service":"agriconnect-backend","timestamp":"..."}`).
- **`GET` / `HEAD /api/health/ready`:** Executes lightweight `SELECT 1` via `JdbcTemplate` (cached for `APP_HEALTH_READINESS_CACHE_SECONDS=10` to avoid DB thrashing), returning `HTTP 200` (`READY`) or `HTTP 503` (`NOT_READY`) with zero infrastructure/JDBC details leaked.
- **Request Correlation (`RequestCorrelationFilter`):**
  - Accepts safe `X-Request-Id` (`^[a-zA-Z0-9._-]{1,64}$`) or generates a UUID v4 fallback.
  - Echoes `X-Request-Id` response header, binds SLF4J `MDC` key `requestId` (included in production console log pattern `[requestId=%X{requestId:-none}]`), and clears `MDC` in `finally`.
  - Logs `WARN` when request duration `>= APP_SLOW_REQUEST_THRESHOLD_MS` (`1500` ms default), recording method, URI path (no query string/body/tokens), HTTP status, and elapsed ms.

---

## 5. Database Indexes & Popularity Caching

- **Flyway `V12__phase25_fk_indexes.sql`:** Adds 6 non-duplicate B-tree indexes covering previously unindexed FK columns:
  1. `idx_complaints_order_id` on `complaints(order_id)`
  2. `idx_complaints_resolved_by` on `complaints(resolved_by)`
  3. `idx_farmer_order_status_history_changed_by` on `farmer_order_status_history(changed_by)`
  4. `idx_inventory_transactions_created_by` on `inventory_transactions(created_by)`
  5. `idx_marketing_campaigns_target_product_id` on `marketing_campaigns(target_product_id)`
  6. `idx_meko_context_artifacts_source_campaign_id` on `meko_context_artifacts(source_campaign_id)`
- **Popularity Aggregation Cache (`ProductActivitySupport`):**
  - Caches public k-anonymous popularity summary aggregates for `APP_POPULARITY_CACHE_SECONDS=30` using an immutable `Map` and double-checked refresh locking (never caching global user-private context or uncommitted read-write transactions).
  - Post-commit cache invalidation triggers automatically after `CartServiceImpl`, `WishlistServiceImpl`, `ReviewServiceImpl`, and `ConsumerOrderServiceImpl` commits.

---

## 6. Neon PostgreSQL Backup & Disaster Recovery Procedure

- **Current Recovery Inventory (`green-art-11749889`):**
  - Production branch: `br-orange-leaf-bie9ztm4` (`production`, currently `V11`, `protected: false`).
  - Recovery branches/snapshots: `pre-phase22-v11-backup` (`br-blue-bread-biuebung`), `pre-cly-v10-backup` (`br-broad-flower-biy1yx6b`), manual snapshot `snap-young-band-bihf7a0z` (V9), and `dev` (`br-flat-flower-bi3gtxhv`, validated at `V12`).
  - **Gap / Plan Limits:** `get_snapshot_schedule` is currently empty, and there is no post-V11 production snapshot yet. Neon free/launch tier branch & snapshot retention limits apply.
- **Pre-Migration & Recovery Procedure:**
  1. **Always** capture a manual Neon snapshot (`create_snapshot`) or backup branch from `br-orange-leaf-bie9ztm4` **before** applying any new production Flyway migration (`V12`).
  2. **Never restore directly onto production.** First restore the target snapshot/LSN onto a fresh isolated recovery branch via Neon Console/MCP (`restore_snapshot` or branch from timestamp/LSN).
  3. Inspect `flyway_schema_history`, table row counts, `SELECT current_setting('neon.branch_id', true)`, and run a read-only smoke verification against the isolated recovery branch.
  4. Only after verification passes, update Render's `JDBC_DATABASE_URL` / `FLYWAY_DATABASE_URL` (or promote via approved Neon restore workflow) during a controlled maintenance window.

---

## 7. Optional Future Monitoring & Deployment Checklist

- **Deferred External Monitoring (Do not enable without approval):**
  - Free-tier uptime monitor (UptimeRobot / Better Stack) polling `HEAD /api/health` and `GET /api/health/ready`.
  - Free-tier Sentry DSN for unhandled frontend React ErrorBoundary exceptions & backend `5xx` alerts.
- **Deployment Checklist (Requires Explicit User Approval Before Executing):**
  1. Create a fresh post-V11 production snapshot on Neon `br-orange-leaf-bie9ztm4`.
  2. Run `V12` against `br-orange-leaf-bie9ztm4` using direct `FLYWAY_DATABASE_URL` and validate `ddl-auto=validate` on pooled `JDBC_DATABASE_URL` (keeping HikariCP `max=5, min=1`).
  3. Commit and push Phase 25 changes to `origin/main`.
  4. Verify Render build completes and `GET/HEAD /api/health` → `200`, `GET /api/health/ready` → `200` (`database: UP`), `X-Request-Id` header echoed.
  5. Verify Vercel serves updated `vercel.json` headers (`Content-Security-Policy`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`) with zero broken assets or checkout flows.
