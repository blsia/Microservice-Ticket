# syntax=docker/dockerfile:1

# --- Build stage ---
FROM golang:1.27-alpine AS build
WORKDIR /src/event-go

# Cache module downloads separately from source changes
COPY event-go/go.mod event-go/go.sum ./
RUN go mod download

COPY event-go/ ./
RUN CGO_ENABLED=0 GOOS=linux go build -trimpath -ldflags="-s -w" -o /out/event-go ./cmd/server

# --- Runtime stage ---
FROM alpine:3.20
RUN apk add --no-cache ca-certificates tzdata wget \
    && adduser -D -H -u 10001 app
COPY --from=build /out/event-go /app/event-go
USER app
EXPOSE 8082
ENTRYPOINT ["/app/event-go"]
