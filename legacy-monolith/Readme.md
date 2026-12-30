# Event-Ticket-Platform

Backend Spring Boot (Java 27) untuk platform tiket event. Arsitektur mengikuti `Modular.md`: Pragmatic Feature-Based Monolith dengan package lowercase `com.example.eventticketplatform` dan struktur per domain (`domain`, `repository`, `service`, `web`).

## Struktur Proyek

```
com.example.eventticketplatform
├── EventTicketPlatformApplication.java
│
├── common/                                # Shared utilities, global exception handlers, security config
│   ├── config/
│   ├── controller/
│   ├── exception/
│   └── security/
│
├── user/                                  # [DOMAIN] User Management & Auth
│   ├── domain/                            # Entities (User), Enums
│   ├── repository/                        # UserRepository
│   ├── service/                           # UserService
│   └── web/                               # UserController & DTOs
│
├── event/                                 # [DOMAIN] Event Management
│   ├── domain/                            # Entities (Event), Enums (EventStatus)
│   ├── repository/                        # EventRepository
│   ├── service/                           # EventService
│   └── web/                               # EventController & DTOs
│
└── ticket/                                # [DOMAIN] Ticketing, QR Codes & Validation
    ├── domain/                            # Entities & Enums (Ticket, TicketType, TicketStatus, QrCode, QrCodeStatus, TicketValidation, TicketValidationMethod, TicketValidationStatus)
    ├── repository/                        # TicketRepository, QrCodeRepository
    ├── service/                           # TicketService, QrCodeService, TicketValidationService
    └── web/                               # TicketController & DTOs
```

## Cara Menjalankan Aplikasi

### Prasyarat
- **Java 27** (sesuai `pom.xml` -> `java.version=27`)
- **Maven** atau gunakan wrapper `./mvnw` (sudah tersedia di root proyek)
- **Docker + Docker Compose** (untuk menjalankan Postgres, Keycloak, Adminer, dan aplikasi sekaligus)
- **Node.js 20+** (opsional, hanya untuk menjalankan frontend Vite)

Semua perintah di bawah dijalankan dari folder `Event-Ticket-Platform/` (tempat `Readme.md`, `pom.xml`, dan `docker-compose.yaml` berada).

### 1. Jalankan seluruh stack dengan Docker Compose (disarankan)

```bash
docker compose up -d --build
```

Perintah ini membangun image aplikasi dari `Dockerfile` lalu menyalakan:

| Layanan | Alamat | Kredensial / Catatan |
| --- | --- | --- |
| Backend API | http://localhost:8080 | Base path `/api/v1/...` |
| Keycloak | http://localhost:9090 | Admin `admin` / `admin`, realm `event-tiket-platform` |
| Adminer | http://localhost:8888 | Server `db`, user `postgres`, password `Postgres`, DB `postgres` |
| PostgreSQL | `localhost:5432` | User `postgres`, password `Postgres`, DB `postgres` |

Perintah helper:
```bash
docker compose ps              # cek status container
docker compose logs -f app     # lihat log aplikasi
docker compose down            # matikan (tambah -v untuk hapus volume Keycloak)
```

Untuk bisa memanggil API, siapkan realm `event-tiket-platform` di Keycloak dengan client `event-ticket-platform-app` (redirect URI `http://localhost:5173/callback`) dan buat user. Ambil access token dari Keycloak lalu kirim header `Authorization: Bearer <access_token>` pada setiap request.

### 2. Jalankan backend saja secara lokal

Nyalahkan dulu dependency yang dibutuhkan:
```bash
docker compose up -d db keycloak
```

Lalu build dan jalankan Spring Boot:
```bash
./mvnw -q -DskipTests compile
./mvnw spring-boot:run
```

Konfigurasi default ada di `src/main/resources/application.properties`:
- `spring.datasource.url=jdbc:postgresql://localhost:6432/postgres?prepareThreshold=0` (via PgBouncer; `postgres` / `Postgres`)
- `spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:9090/realms/event-tiket-platform`

Nilai bisa di-override lewat argumen atau environment variable. Contoh menjalankan dengan H2 in-memory (tanpa Postgres) namun tetap memakai issuer Keycloak:
```bash
./mvnw spring-boot:run \
  -Dspring.datasource.url='jdbc:h2:mem:devdb;NON_KEYWORDS=END,VALUE' \
  -Dspring.datasource.driver-class-name=org.h2.Driver \
  -Dspring.datasource.username=sa \
  -Dspring.datasource.password= \
  -Dspring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect
```

### 3. Jalankan tes

```bash
./mvnw test
```

Tes memakai `src/test/resources/application.properties` (H2 in-memory, `ddl-auto=create-drop`) dan `JwtDecoder` di-mock, sehingga bisa dijalankan tanpa Docker/Keycloak.

### 4. Jalankan frontend (opsional)

```bash
cd frontend
npm install
npm run dev
```

Buka http://localhost:5173. Vite mem-proxy `/api` ke `http://localhost:8080` (`frontend/vite.config.ts`), dan OIDC client mengarah ke `http://localhost:9090/realms/event-tiket-platform` dengan `client_id: event-ticket-platform-app` (`frontend/src/main.tsx`). Untuk mock data tanpa backend: `npm run mocks` (json-server di port 3000).

### Endpoint utama (membutuhkan Bearer JWT)

- `POST /api/v1/events` — buat event beserta ticket type
- `GET /api/v1/events` — daftar event milik organizer (mendukung `Pageable`)
- `GET /api/v1/events/{eventId}` — detail event
- `PUT /api/v1/events/{eventId}` — update event beserta ticket type

### Endpoint Tiket & QR Code (membutuhkan Bearer JWT)

- `GET /api/v1/tickets` — daftar tiket milik user (mendukung `Pageable`, `page`/`size`)
- `GET /api/v1/tickets/{ticketId}` — detail tiket (termasuk event, harga, deskripsi, tanggal)
- `GET /api/v1/tickets/{ticketId}/qr-codes` — ambil gambar QR code tiket (PNG)
- `POST /api/v1/ticket-validations` — validasi tiket (`{ "id": "<ticket-id>", "method": "QR_SCAN|MANUAL" }`)
