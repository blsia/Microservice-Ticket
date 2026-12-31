# Migration Checklist — Monolith -> Microservices

## 0. Keputusan (default dipakai)
- [x] Auth: Keycloak JWT (existing), divalidasi di gateway + services
- [x] Build: Maven multi-module
- [x] Sync: OpenFeign + Resilience4j
- [x] Discovery: Eureka
- [x] DB: PostgreSQL per service + Flyway
- [ ] Async event bus (Kafka/RabbitMQ) — tahap lanjut

## 1. Pisahkan domain & kepemilikan data
- [x] Identifikasi bounded context: user, event, ticket
- [x] Pecah entity JPA: hapus relasi JPA lintas domain (`User<->Event`, `Ticket->User`, `TicketType->Event`)
- [x] Ganti dengan referensi ID: `events.organizer_id`, `ticket_types.event_id`, `ticket.purchaser_id`
- [x] Schema terpisah + Flyway per service

## 2. Kode yang dipindah / diubah
- [x] `common/*` -> `common-lib` (exception base, error DTO, JWT converter) + security config per service
- [x] `user/*` -> `user-service` (entity User, repo, provisioning filter, /users API)
- [x] `event/*` -> `event-java` (entity Event, repo, service, controller, published controller)
- [x] Alternatif Go untuk domain Event: `event-go` (drop-in replacement, API + schema + Eureka app name sama)
- [x] `ticket/*` -> `ticket-service` (Ticket/TicketType/QrCode/Validation + QR generation)
- [x] Tambah endpoint internal `event-service`: `GET /internal/events/{id}`
- [x] Tambah alur purchase ticket (`POST /api/v1/tickets/purchase`) yang memanggil event-service via Feign

## 3. Kontrak antar service
- [x] `event-java -> user-service`: `GET /api/v1/users/{id}` (Feign, fallback)
- [x] `event-go -> user-service`: `GET /api/v1/users/{id}` (http.Client + gobreaker, fallback; Eureka resolve)
- [x] `ticket-service -> event-service`: `GET /internal/events/{id}` (Feign, circuit breaker, fail-closed; bekerja untuk Java maupun Go)
- [x] Propagasi JWT antar service (Feign RequestInterceptor)

## 4. Infra
- [x] Eureka discovery-server
- [x] Spring Cloud Gateway routes + JWT validation
- [x] Dockerfile per service
- [x] docker-compose: 3 Postgres + Redis + Keycloak + Eureka + Gateway + 3 services
- [x] Profile compose `java` / `go` untuk memilih implementasi Event service (event-java / event-go)

## 5. Langkah migrasi data (prod)
- [ ] Freeze write / maintenance window
- [ ] Export data monolith per tabel
- [ ] Transform: isi kolom ID referensi (`organizer_id`, `event_id`, `purchaser_id`) dari relasi lama
- [ ] Import ke `user_db`, `event_db`, `ticket_db` (urutan: user -> event -> ticket_types -> ticket -> qr_codes -> ticket_validations)
- [ ] Verifikasi row count & integritas referensi ID
- [ ] Cutover traffic via gateway

## 6. Hardening / next steps (disarankan)
- [ ] Ganti `user-service` issuance JWT sendiri jika ingin lepas dari Keycloak (besar: login, refresh, key rotation)
- [ ] Tambah Kafka/RabbitMQ event: `TicketPurchased`, `EventUpdated` (idempotent consumer)
- [ ] Outbox pattern untuk publish event atomik dengan transaksi DB
- [ ] Tambah contract test (Spring Cloud Contract) untuk Feign API
- [ ] Centralized config (Spring Cloud Config) + distributed tracing (Micrometer/OTel + Zipkin/Tempo)
- [ ] Rate limiting & authZ policy lebih granular di gateway
- [ ] Pisahkan role staff/organizer untuk endpoint validasi/pembuatan ticket type
