# event-go — Event Service (Go)

Implementasi Go untuk domain **Event** saja. Ini adalah *drop-in replacement* untuk
`event-java`: API, schema database (`event_db.events`), nama aplikasi Eureka
(`event-service`), dan kontrak ke `ticket-service` / `user-service` dibuat sama,
sehingga bisa ditukar lewat gateway tanpa mengubah service lain.

Kode Java tetap ada di `event-java/` sebagai pembanding. Tidak ada kode Go yang
memanggil atau bergantung pada kode Java.

## Menjalankan

Pilih salah satu (atau dua-duanya) lewat Docker Compose profile di root repo:

```bash
# Stack dengan event-java (host port 8082)
docker compose --profile java up --build

# Stack dengan event-go (host port 8084, tetapi port internal/Eureka tetap 8082)
docker compose --profile go up --build

# Dua-duanya sekaligus (gateway load-balance ke keduanya karena nama Eureka sama)
docker compose --profile java --profile go up --build
```

> Service dengan `profiles` tidak ikut `docker compose up` tanpa flag profile.
> Service lain (gateway, user, ticket, dsb.) tetap jalan seperti biasa.

Build & cek lokal tanpa Docker:

```bash
cd event-go
go build ./...
go vet ./...
go test ./...
```

Konfigurasi environment (nama sama dengan Java supaya compose tidak perlu diubah):

| Env | Default | Keterangan |
|---|---|---|
| `SERVER_PORT` | `8082` | Port HTTP |
| `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | `jdbc:postgresql://localhost:5434/event_db` / `postgres` / `postgres` | Bisa juga pakai `EVENT_DB_URL` (URL PostgreSQL biasa) |
| `SPRING_DATA_REDIS_HOST` / `SPRING_DATA_REDIS_PORT` / `SPRING_DATA_REDIS_PASSWORD` | `localhost` / `6379` / kosong | Redis cache |
| `CACHE_TTL_SECONDS` | `300` | TTL cache (5 menit, sama dengan Java) |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` | `http://localhost:9090/realms/event-ticket-platform` | Issuer Keycloak; JWKS diambil via OIDC discovery |
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` | `http://localhost:8761/eureka/` | Eureka server |
| `APP_NAME` | `event-service` | Nama app di Eureka (sengaja sama dengan Java) |
| `EUREKA_ENABLED` | `true` | `false` untuk mematikan registrasi Eureka |
| `USER_SERVICE_URL` | `http://localhost:8081` | Fallback jika lookup Eureka gagal |

## Endpoint (sama persis dengan event-java)

| Method | Path | Auth | Keterangan |
|---|---|---|---|
| GET | `/actuator/health`, `/actuator/info` | public | Health/Info |
| GET | `/api/v1/published-events?q=&page=&size=&sort=` | public | List/search event `PUBLISHED` (case-insensitive `name ILIKE`) |
| GET | `/api/v1/published-events/{eventId}` | public | Detail event `PUBLISHED` |
| POST | `/api/v1/events` | JWT | Buat event (organizerId = `sub` JWT); panggil user-service (fallback `unknown`) |
| GET | `/api/v1/events` | JWT | List event milik organizer (paged) |
| GET | `/api/v1/events/{eventId}` | JWT | Detail event milik organizer |
| PUT | `/api/v1/events/{eventId}` | JWT | Update event milik organizer (body `id` wajib = path) |
| DELETE | `/api/v1/events/{eventId}` | JWT | Hapus event milik organizer (204) |
| GET | `/internal/events/{eventId}` | JWT | Internal, dipakai `ticket-service` (tidak di-route gateway) |

Format response list mengikuti `Page<T>` Spring Data (`content`, `totalElements`,
`totalPages`, `number`, `size`, `first`, `last`, `pageable`, `sort`, ...), format
tanggal `LocalDateTime` tanpa timezone (`2026-12-31T20:00:00`), dan error mengikuti
`ApiErrorResponse` (`timestamp`, `status`, `error`, `message`, `path`).

## Perbandingan Java vs Go

| Aspek | `event-java` (Spring Boot) | `event-go` (Go stdlib) |
|---|---|---|
| Bahasa / runtime | Java 17 + Spring Boot 3 | Go 1.27, `net/http` (`ServeMux` pattern method) |
| Ukuran artefak | fat JAR (~50 MB) + JVM | 1 binary statis (~10 MB) + Alpine |
| Startup | Beberapa detik (Spring context + Hibernate) | Milidetik |
| HTTP & routing | `@RestController`, Spring MVC | `http.ServeMux` (`GET /api/v1/events/{eventId}`) |
| Validasi request | Jakarta Bean Validation (`@NotBlank`, `@NotNull`) | Method `Validate()` manual di struct request |
| Akses DB | Spring Data JPA + Hibernate (`ddl-auto: validate`) | `pgx/v5` pool + SQL manual (parameterized, sort whitelist) |
| Migrasi schema | Flyway (`V1__create_events.sql`) | SQL embedded yang idempotent (`CREATE TABLE IF NOT EXISTS`), schema sama |
| Mapping JSON | Jackson | `encoding/json` + custom `LocalDateTime` |
| Error handling | `@RestControllerAdvice` di `common-lib` | `apperr.Error` + helper `handleError` |
| Auth JWT | Spring Security OAuth2 Resource Server | `golang-jwt/jwt/v5` + `MicahParks/keyfunc/v3` (JWKS auto-refresh) |
| Cache | Spring Cache + Redis, `JdkSerializationRedisSerializer`, prefix `cacheName::key`, TTL 300s | Redis JSON (`encoding/json`), prefix `event-go:`, TTL 300s; gagal Redis = cache miss (fail-open); invalidasi `SCAN` + `DEL` |
| Panggil user-service | OpenFeign + Resilience4j circuit breaker + fallback | `http.Client` + `sony/gobreaker/v2` + fallback `{id, "unknown", nil}`; resolve via Eureka |
| Service discovery | Spring Cloud Netflix Eureka Client | REST client Eureka minimal (register, heartbeat 30s, deregister, resolve `USER-SERVICE` cache 30s) |
| Observability | Actuator (`health,info,metrics`) + Micrometer | `/actuator/health`, `/actuator/info`, structured log JSON (`log/slog`) |
| Dependency | Maven multi-module | `go.mod` (pgx, go-redis, jwt, keyfunc, gobreaker, uuid) |

Detail cache (keduanya tetap memakai Redis yang sama, tetapi tidak saling baca):

- Java: key `eventById::pub:<id>`, `eventById::any:<id>`, `publishedEvents::...`,
  `publishedEventSearch::...`, `organizerEvents::...`; value binary JDK-serialized.
- Go: key `event-go:event:pub:<id>`, `event-go:event:any:<id>`,
  `event-go:events:published:...`, `event-go:events:search:<q>:...`,
  `event-go:events:organizer:<id>:...`; value JSON. Prefix terpisah sehingga
  entries Java dan Go tidak pernah bertabrakan walau satu Redis.

## Perilaku yang sengaja disamakan

- `POST /api/v1/events` → `201`, `createdAt`/`updatedAt` diisi server, `organizerId` dari `sub` JWT.
- `PUT` wajib menyertakan `id` di body dan harus sama dengan `{eventId}`:
  `"Event ID can't be null"` / `"Can't update the id of an event"`.
- `DELETE` event yang bukan milik organizer → tetap `204` (tidak bocor keberadaan event).
- `PUT /api/v1/events/{id}` untuk event yang bukan milik organizer / tidak ada → `404` JSON `"Event not found: <id>"`.
- `GET` detail event milik organizer lain / tidak ada → `404` **tanpa body** (sama seperti `ResponseEntity.notFound().build()` di Java).
- `GET /api/v1/published-events/{id}` hanya mengembalikan event `PUBLISHED`, selain itu `404` tanpa body.
- Event yang baru dibuat dengan status `PUBLISHED` langsung muncul di endpoint publik.
- Field wajib: `name`, `start`, `venue`, `status` (`DRAFT|PUBLISHED|CANCELLED|COMPLETED`).

## Perbedaan yang perlu diketahui

- **Validasi pesan error** tidak identik kata-per-kata dengan Bean Validation
  (status HTTP `400` dan bentuk JSON tetap sama).
- **Transaksi**: Java memakai `@Transactional`; Go memakai operasi SQL tunggal per
  request (create/update/delete masing-masing satu statement, aman tanpa transaksi multi-statement).
- **Redis cache**: Go tidak men-cache `getForOrganizer` (sama seperti Java), tetapi
  invalidasi Go menghapus seluruh prefix `event-go:` pada setiap create/update/delete,
  sedangkan Java men-evict cache spesifik via `@CacheEvict`.
- **Eureka metadata** lebih ringkas di Go (tanpa metadata Spring tambahan).
- **Endpoint actuator** hanya `health` dan `info` (tanpa `metrics`).
