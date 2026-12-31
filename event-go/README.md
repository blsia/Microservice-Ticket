# event-go — Event Service (Go)

Implementasi Go untuk domain **Event**. API, schema database (`event_db.events`),
nama aplikasi Eureka (`event-service`), dan kontrak ke `ticket-service` /
`user-service` mengikuti kontrak microservices.

## Menjalankan

Lewat Docker Compose di root repo:

```bash
docker compose up --build
```

Event-go berjalan di host port **8084** (port internal/Eureka tetap **8082**).

Build & cek lokal tanpa Docker:

```bash
cd event-go
go build ./...
go vet ./...
go test ./...
```

Konfigurasi environment:

| Env | Default | Keterangan |
|---|---|---|
| `SERVER_PORT` | `8082` | Port HTTP |
| `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | `jdbc:postgresql://localhost:5434/event_db` / `postgres` / `postgres` | Bisa juga pakai `EVENT_DB_URL` (URL PostgreSQL biasa) |
| `SPRING_DATA_REDIS_HOST` / `SPRING_DATA_REDIS_PORT` / `SPRING_DATA_REDIS_PASSWORD` | `localhost` / `6379` / kosong | Redis cache |
| `CACHE_TTL_SECONDS` | `300` | TTL cache (5 menit) |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` | `http://localhost:9090/realms/event-ticket-platform` | Issuer Keycloak; JWKS diambil via OIDC discovery |
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` | `http://localhost:8761/eureka/` | Eureka server |
| `APP_NAME` | `event-service` | Nama app di Eureka |
| `EUREKA_ENABLED` | `true` | `false` untuk mematikan registrasi Eureka |
| `USER_SERVICE_URL` | `http://localhost:8081` | Fallback jika lookup Eureka gagal |

## Endpoint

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

## Cache

- Redis JSON dengan prefix `event-go:` dan TTL 300 detik.
- Key: `event-go:event:pub:<id>`, `event-go:event:any:<id>`,
  `event-go:events:published:...`, `event-go:events:search:<q>:...`,
  `event-go:events:organizer:<id>:...`.
- Gagal Redis diperlakukan sebagai cache miss (fail-open).
- Invalidasi menghapus seluruh prefix `event-go:` pada setiap create/update/delete event.

## Perilaku API

- `POST /api/v1/events` → `201`, `createdAt`/`updatedAt` diisi server, `organizerId` dari `sub` JWT.
- `PUT` wajib menyertakan `id` di body dan harus sama dengan `{eventId}`:
  `"Event ID can't be null"` / `"Can't update the id of an event"`.
- `DELETE` event yang bukan milik organizer → tetap `204` (tidak bocor keberadaan event).
- `PUT /api/v1/events/{id}` untuk event yang bukan milik organizer / tidak ada → `404` JSON `"Event not found: <id>"`.
- `GET` detail event milik organizer lain / tidak ada → `404` tanpa body.
- `GET /api/v1/published-events/{id}` hanya mengembalikan event `PUBLISHED`, selain itu `404` tanpa body.
- Event yang baru dibuat dengan status `PUBLISHED` langsung muncul di endpoint publik.
- Field wajib: `name`, `start`, `venue`, `status` (`DRAFT|PUBLISHED|CANCELLED|COMPLETED`).
- Validasi request memakai method `Validate()` manual; status error `400` dan bentuk JSON `ApiErrorResponse` tetap konsisten.
- Operasi create/update/delete masing-masing satu statement SQL (aman tanpa transaksi multi-statement).
- Eureka metadata ringkas; endpoint actuator hanya `health` dan `info`.
