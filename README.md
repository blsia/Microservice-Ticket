# Event Ticket Platform — Microservices

Refactor dari monolith (`legacy-monolith/`) menjadi arsitektur microservices (Maven multi-module).

## Modul / Service
- `discovery-server` (Eureka) — port **8761**
- `api-gateway` (Spring Cloud Gateway + JWT resource server) — port **8080**
- `common-lib` (shared DTO/exception/security util; **tanpa JPA entity**)
- `user-service` (User/Auth provisioning dari JWT Keycloak) — port **8081**, DB `user_db`
- `event-go` (Event management, Go) — port internal **8082** (host **8084**), DB `event_db`, Eureka app name `event-service`
- `ticket-service` (Ticket, TicketType, QR, Validation) — port **8083**, DB `ticket_db`

## Default keputusan (sesuai konfirmasi "default")
- Auth: **JWT HS256** (`JWT_SECRET` bersama) yang diterbitkan `user-service` (`POST /api/v1/auth/register`, `GET /api/v1/auth/verify-email`, `POST /api/v1/auth/login`) dengan verifikasi email via **RabbitMQ**.
- Build: **Maven multi-module**
- Sync comms: **OpenFeign + Resilience4j** (circuit breaker + fallback)
- Discovery: **Eureka**
- DB: **PostgreSQL per service** + **Flyway**
- Async (Kafka/RabbitMQ): belum diaktifkan; disiapkan sebagai langkah berikutnya (lihat checklist).

## Struktur
```text
eventticketplatform-microservice/
  pom.xml (parent)
  common-lib/
  discovery-server/
  api-gateway/
  user-service/
  event-go/               # Event service — Go (lihat event-go/README.md)
  ticket-service/
  frontend/               # React + Vite SPA
  docker-compose.yml
  legacy-monolith/        # salinan source monolith asli (referensi)
```

## Dependency Graph (runtime)
```mermaid
flowchart LR
    Client["Client"] --> GW["api-gateway (:8080)"]
    GW -->|"/api/v1/users/**"| US["user-service (:8081)"]
    GW -->|"/api/v1/events/**, /api/v1/published-events/**"| EG["event-go (:8082 / host :8084)"]
    GW -->|"/api/v1/tickets/**, /api/v1/ticket-types/**, /api/v1/ticket-validations/**"| TS["ticket-service (:8083)"]

    TS -->|"GET /internal/events/{id} (Feign + JWT)"| EG
    EG -->|"GET /api/v1/users/{id} (HTTP + gobreaker + JWT)"| US

    US -.->|"Register & Resolve"| EUR["discovery-server / Eureka (:8761)"]
    EG -.->|"Register & Resolve"| EUR
    TS -.->|"Register & Resolve"| EUR
    GW -.->|"LoadBalancer lb://"| EUR
```

- Client -> `api-gateway` -> `user-service` / `event-service` / `ticket-service`
- `event-go` (Eureka app `event-service`) --> `user-service` (`GET /api/v1/users/{id}`) [validate organizer; fallback]
- `ticket-service` --OpenFeign--> `event-service` (`GET /internal/events/{id}`) [validate event PUBLISHED before purchase; fallback fail-closed]
- Semua service register ke `discovery-server` (Eureka)
- Semua service & gateway validate JWT ke Keycloak

## Database per service (terisolasi)
### user_db (`user-service`)
- `users(id UUID PK, name, email, created_at, updated_at)`

### event_db (`event-service` — event-go)
- `events(id UUID PK, name, start_time, end_time, venue, sales_start, sales_end, status, organizer_id UUID, created_at, updated_at)`
- `organizer_id` adalah **referensi logis** ke user-service (bukan FK lintas DB).

### ticket_db (`ticket-service`)
- `ticket_types(id UUID PK, name, price, description, total_available, event_id UUID, created_at, updated_at)`
- `ticket(id UUID PK, status, ticket_type_id FK, purchaser_id UUID, created_at, updated_at)`
- `qr_codes(id UUID PK, status, value TEXT, ticket_id FK, created_at, updated_at)`
- `ticket_validations(id UUID PK, status, method, ticket_id FK, created_at, updated_at)`
- `event_id` / `purchaser_id` adalah **referensi logis** (bukan FK lintas DB).

## API Routing (Gateway :8080)
- `/api/v1/users/**` -> `user-service`
- `/api/v1/events/**`, `/api/v1/published-events/**` -> `event-service`
- `/api/v1/tickets/**`, `/api/v1/ticket-validations/**`, `/api/v1/ticket-types/**` -> `ticket-service`
- Public: `GET /api/v1/published-events/**`
- Lainnya: butuh Bearer JWT (Keycloak)

## Endpoint penting (ringkas)
- user-service: `GET /api/v1/users/me`, `GET /api/v1/users/{id}`
- event-service: CRUD `/api/v1/events`, public `/api/v1/published-events`, internal `/internal/events/{id}`
- ticket-service: `GET /api/v1/tickets`, `GET /api/v1/tickets/{ticketId}`, `POST /api/v1/tickets/purchase`, `GET /api/v1/tickets/{ticketId}/qr-codes`,
  `POST /api/v1/ticket-types`, `GET /api/v1/ticket-types?eventId=...`, `POST /api/v1/ticket-validations`

## Build & Run (local)
```bash
mvn clean package -DskipTests
docker compose up --build
```

Akses: Frontend http://localhost:5173 (`cd frontend && npm run dev`), Gateway http://localhost:8080, Eureka http://localhost:8761, RabbitMQ http://localhost:15672, Adminer http://localhost:8889.
Event service (event-go) langsung: http://localhost:8084.

## CI/CD (GitHub Actions)
Workflow: [`.github/workflows/ci-cd.yml`](.github/workflows/ci-cd.yml), trigger: PR ke `main`, push ke `main`, tag `v*`, atau manual via **Actions → CI/CD → Run workflow**.

| Job | Yang dilakukan |
| --- | --- |
| `java-build` | `mvn -B -ntp clean verify` (JDK 21, cache Maven) lalu upload JAR service |
| `go-build` | `go build ./...`, `go vet ./...`, `go test ./...` untuk `event-go` |
| `compose-validate` | `docker compose config -q` |
| `docker` (matrix 5 service) | Build image semua service; **push ke GHCR hanya di push `main` / tag `v*`** (PR: build saja) |

Image yang dipublikasikan ke GHCR (`GITHUB_TOKEN` + permission `packages: write`):
- `ghcr.io/blsia/microservice-ticket/discovery-server`
- `ghcr.io/blsia/microservice-ticket/api-gateway`
- `ghcr.io/blsia/microservice-ticket/user-service`
- `ghcr.io/blsia/microservice-ticket/ticket-service`
- `ghcr.io/blsia/microservice-ticket/event-go`

Tag image: `main`, `latest`, `sha-<short>` untuk push ke `main`; `vX.Y.Z`, `X.Y.Z`, `X.Y`, `sha-<short>` untuk tag rilis; `pr-<number>` hanya di-build (tidak di-push) saat PR.

```bash
docker pull ghcr.io/blsia/microservice-ticket/api-gateway:latest
```

> Deploy ke server belum termasuk di workflow (belum ada target deploy). Artefak CD saat ini adalah image di GHCR; job deploy (SSH/VPS/K8s) bisa ditambahkan setelah targetnya tersedia.

## Catatan desain penting
- **Tidak ada shared JPA entity/repository** antar service. `common-lib` hanya util/DTO/error/security.
- **Tidak ada query lintas DB**. Relasi lintas domain pakai ID + REST (Feign).
- `ticket-service` memvalidasi event ke `event-service` sebelum purchase (circuit breaker; fail-closed saat event-service down).
- JWT diverifikasi di gateway & tiap service (defense in depth). Token diteruskan saat Feign call.

## Redis (caching)
- Redis 7 ditambahkan di `docker-compose.yml` (`redis`, port `6379`, persistent AOF, healthcheck).
- `event-go` pakai Redis JSON dengan prefix `event-go:`.
- Cache TTL: 5 menit (`CACHE_TTL_SECONDS=300`).
- Config env di compose: `SPRING_DATA_REDIS_HOST=redis`, `SPRING_DATA_REDIS_PORT=6379`.
- Verifikasi:
  - Build Java: `mvn -DskipTests package` ✅
  - Build Go: `cd event-go && go build ./... && go vet ./...` ✅
  - Compose validate: `docker compose config -q` ✅

## Event Service (Go)
`event-go/` adalah satu-satunya implementasi domain Event: Go 1.27, `net/http`, `pgx/v5`, SQL manual, `gobreaker`, Redis JSON, dan Eureka client minimal.

Detail ada di [`event-go/README.md`](event-go/README.md).
