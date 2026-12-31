package config

import (
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"
)

// Config intentionally reads the same environment variable names as the Java
// service (SPRING_DATASOURCE_URL, SPRING_DATA_REDIS_HOST, ...) so both
// implementations can be swapped in docker-compose without touching env vars.
type Config struct {
	Port           string
	InstancePort   int
	InstanceID     string
	AppName        string
	DatabaseURL    string
	RedisHost      string
	RedisPort      string
	RedisPassword  string
	RedisDB        int
	CacheTTL       time.Duration
	JWTIssuer      string
	EurekaEnabled  bool
	EurekaURL      string
	UserServiceURL string
}

func Load() Config {
	port := env("SERVER_PORT", "8082")
	instancePort, err := strconv.Atoi(port)
	if err != nil {
		instancePort = 8082
	}
	redisDB, err := strconv.Atoi(env("SPRING_DATA_REDIS_DATABASE", "0"))
	if err != nil {
		redisDB = 0
	}
	eurekaEnabled, err := strconv.ParseBool(env("EUREKA_ENABLED", "true"))
	if err != nil {
		eurekaEnabled = true
	}
	cacheTTLSeconds, err := strconv.Atoi(env("CACHE_TTL_SECONDS", "300"))
	if err != nil || cacheTTLSeconds <= 0 {
		cacheTTLSeconds = 300
	}
	return Config{
		Port:           port,
		InstancePort:   instancePort,
		InstanceID:     env("EUREKA_INSTANCE_INSTANCE_ID", ""),
		AppName:        env("APP_NAME", "event-service"),
		DatabaseURL:    buildDatabaseURL(),
		RedisHost:      env("SPRING_DATA_REDIS_HOST", "localhost"),
		RedisPort:      env("SPRING_DATA_REDIS_PORT", "6379"),
		RedisPassword:  env("SPRING_DATA_REDIS_PASSWORD", ""),
		RedisDB:        redisDB,
		CacheTTL:       time.Duration(cacheTTLSeconds) * time.Second, // 300s, same as event-java spring.cache.redis.time-to-live
		JWTIssuer:      env("SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI", "http://localhost:9090/realms/event-ticket-platform"),
		EurekaEnabled:  eurekaEnabled,
		EurekaURL:      env("EUREKA_CLIENT_SERVICEURL_DEFAULTZONE", "http://localhost:8761/eureka/"),
		UserServiceURL: env("USER_SERVICE_URL", "http://localhost:8081"),
	}
}

func env(key, fallback string) string {
	if v := strings.TrimSpace(os.Getenv(key)); v != "" {
		return v
	}
	return fallback
}

// buildDatabaseURL accepts a plain PostgreSQL URL (EVENT_DB_URL) or the Spring
// JDBC URL (SPRING_DATASOURCE_URL, e.g. jdbc:postgresql://event-db:5432/event_db)
// and applies SPRING_DATASOURCE_USERNAME/PASSWORD as pgx expects credentials
// inside the connection URL.
func buildDatabaseURL() string {
	if v := env("EVENT_DB_URL", ""); v != "" {
		return v
	}
	raw := env("SPRING_DATASOURCE_URL", "jdbc:postgresql://localhost:5434/event_db")
	raw = strings.TrimPrefix(raw, "jdbc:")
	u, err := url.Parse(raw)
	if err != nil {
		return raw
	}
	if u.Scheme == "postgresql" {
		u.Scheme = "postgres"
	}
	if u.User == nil {
		u.User = url.UserPassword(
			env("SPRING_DATASOURCE_USERNAME", "postgres"),
			env("SPRING_DATASOURCE_PASSWORD", "postgres"),
		)
	}
	q := u.Query()
	if q.Get("sslmode") == "" {
		q.Set("sslmode", "disable")
		u.RawQuery = q.Encode()
	}
	return u.String()
}
