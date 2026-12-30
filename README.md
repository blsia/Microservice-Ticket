# Event Ticket Platform — Microservices

Refactor dari monolith (`legacy-monolith/`) menjadi arsitektur microservices (Maven multi-module).

## Modul / Service
- `discovery-server` (Eureka) — port **8761**
- `api-gateway` (Spring Cloud Gateway + JWT resource server) — port **8080**
- `common-lib` (shared DTO/exception/security util; **tanpa JPA entity**)
- `user-service` (User/Auth provisioning dari JWT Keycloak) — port **8081**, DB `user_db`
- `event-service` (Event management) — port **8082**, DB `event_db`
- `ticket-service` (Ticket, TicketType, QR, Validation) — port **8083**, DB `ticket_db`

## Default keputusan (sesuai konfirmasi "default")
- Auth: **Keycloak JWT** (issuer existing). Gateway & service mem-validasi JWT; `user-service` melakukan provisioning user dari claim JWT.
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
  event-service/
  ticket-service/
  docker-compose.yml
  legacy-monolith/        # salinan source monolith asli (referensi)
```

## Dependency Graph (runtime)
- Client -> `api-gateway` -> `user-service` / `event-service` / `ticket-service`
- `event-service` --OpenFeign--> `user-service` (`GET /api/v1/users/{id}`) [validate organizer; fallback]
- `ticket-service` --OpenFeign--> `event-service` (`GET /internal/events/{id}`) [validate event PUBLISHED before purchase; fallback fail-closed]
- Semua service register ke `discovery-server` (Eureka)
- Semua service & gateway validate JWT ke Keycloak

## Database per service (terisolasi)
### user_db (`user-service`)
- `users(id UUID PK, name, email, created_at, updated_at)`

### event_db (`event-service`)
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
- ticket-service: `GET/POST /api/v1/tickets`, `POST /api/v1/tickets/purchase`, `GET /api/v1/tickets/{id}/qr-codes`,
  `POST /api/v1/ticket-types`, `GET /api/v1/ticket-types?eventId=...`, `POST /api/v1/ticket-validations`

## Build & Run (local)
```bash
mvn clean package -DskipTests
docker compose up --build
```
Akses: Gateway http://localhost:8080, Eureka http://localhost:8761, Keycloak http://localhost:9090, Adminer http://localhost:8888.

## Catatan desain penting
- **Tidak ada shared JPA entity/repository** antar service. `common-lib` hanya util/DTO/error/security.
- **Tidak ada query lintas DB**. Relasi lintas domain pakai ID + REST (Feign).
- `ticket-service` memvalidasi event ke `event-service` sebelum purchase (circuit breaker; fail-closed saat event-service down).
- JWT diverifikasi di gateway & tiap service (defense in depth). Token diteruskan saat Feign call.

## Redis (caching)
- Redis 7 ditambahkan di `docker-compose.yml` (`redis`, port `6379`, persistent AOF, healthcheck).
- `event-service` pakai Spring Cache + Redis (`spring-boot-starter-cache`, `spring-boot-starter-data-redis`).
- Cache TTL: 5 menit (`spring.cache.redis.time-to-live: 300000`, juga default di `CacheConfig`).
- Cache entries (namespace `eventById`, `publishedEvents`, `publishedEventSearch`, `organizerEvents`):
  - Single event: `getPublished`, `getById`
  - List/pagination: `listPublished`, `searchPublished`, `listForOrganizer`
- Cache invalidation: create/update/delete event membersihkan cache terkait (`@CacheEvict`).
- Config env di compose: `SPRING_DATA_REDIS_HOST=redis`, `SPRING_DATA_REDIS_PORT=6379`.
- Verifikasi:
  - Build: `mvn -DskipTests package` ✅
  - Compose validate: `docker compose config -q` ✅
