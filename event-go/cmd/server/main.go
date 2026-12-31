package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/redis/go-redis/v9"

	"github.com/example/eventticketplatform/event-go/internal/auth"
	"github.com/example/eventticketplatform/event-go/internal/cache"
	"github.com/example/eventticketplatform/event-go/internal/client"
	"github.com/example/eventticketplatform/event-go/internal/config"
	"github.com/example/eventticketplatform/event-go/internal/database"
	"github.com/example/eventticketplatform/event-go/internal/eureka"
	"github.com/example/eventticketplatform/event-go/internal/httpapi"
	"github.com/example/eventticketplatform/event-go/internal/repository"
	"github.com/example/eventticketplatform/event-go/internal/service"
)

func main() {
	log := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	slog.SetDefault(log)

	cfg := config.Load()
	log.Info("starting event-go",
		"port", cfg.Port,
		"jwtIssuer", cfg.JWTIssuer,
		"eurekaEnabled", cfg.EurekaEnabled,
		"eurekaUrl", cfg.EurekaURL,
	)

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	// --- PostgreSQL ---
	pool, err := connectDB(ctx, cfg.DatabaseURL, log)
	if err != nil {
		log.Error("failed to connect to postgres", "error", err)
		os.Exit(1)
	}
	defer pool.Close()
	if err := database.Migrate(ctx, pool); err != nil {
		log.Error("database migration failed", "error", err)
		os.Exit(1)
	}
	log.Info("database ready")

	// --- Redis (cache fails open if unavailable) ---
	redisAddr := net.JoinHostPort(cfg.RedisHost, cfg.RedisPort)
	rdb := redis.NewClient(&redis.Options{
		Addr:     redisAddr,
		Password: cfg.RedisPassword,
		DB:       cfg.RedisDB,
	})
	defer rdb.Close()
	pingCtx, cancelPing := context.WithTimeout(ctx, 2*time.Second)
	if err := rdb.Ping(pingCtx).Err(); err != nil {
		log.Warn("redis unreachable at startup; cache calls will fail open", "addr", redisAddr, "error", err)
	} else {
		log.Info("redis connected", "addr", redisAddr)
	}
	cancelPing()
	eventCache := cache.New(rdb, "event-go", cfg.CacheTTL, log)

	// --- Eureka (service discovery) ---
	var eurekaClient *eureka.Client
	if cfg.EurekaEnabled {
		instanceID := cfg.InstanceID
		if instanceID == "" {
			host, _ := os.Hostname()
			instanceID = fmt.Sprintf("event-go:%s:%d", host, cfg.InstancePort)
		}
		eurekaClient = eureka.New(cfg.EurekaURL, cfg.AppName, instanceID, cfg.InstancePort, log)
		eurekaClient.Start(ctx)
	}

	// --- Wiring ---
	verifier := auth.NewVerifier(cfg.JWTIssuer, log)
	if cfg.JWTSecret != "" {
		verifier.SetSecret(cfg.JWTSecret)
	}
	userClient := client.NewUserClient(cfg.UserServiceURL, eurekaClient, log)
	repo := repository.NewEventRepository(pool)
	svc := service.NewEventService(repo, eventCache, userClient, log)
	api := httpapi.NewAPI(svc, verifier, log)

	srv := &http.Server{
		Addr:              ":" + cfg.Port,
		Handler:           api.Router(),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      15 * time.Second,
		IdleTimeout:       60 * time.Second,
	}

	go func() {
		log.Info("http server listening", "addr", srv.Addr)
		if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Error("http server error", "error", err)
			stop()
		}
	}()

	<-ctx.Done()
	log.Info("shutdown signal received")

	shutdownCtx, cancelShutdown := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancelShutdown()
	if err := srv.Shutdown(shutdownCtx); err != nil {
		log.Warn("graceful http shutdown failed", "error", err)
	}
	if eurekaClient != nil {
		deregCtx, cancelDereg := context.WithTimeout(context.Background(), 3*time.Second)
		eurekaClient.Deregister(deregCtx)
		cancelDereg()
	}
	log.Info("event-go stopped")
}

// connectDB retries for up to ~30s so container start ordering is forgiving.
func connectDB(ctx context.Context, dsn string, log *slog.Logger) (*pgxpool.Pool, error) {
	var lastErr error
	for attempt := 1; attempt <= 15; attempt++ {
		pool, err := pgxpool.New(ctx, dsn)
		if err == nil {
			pingCtx, cancel := context.WithTimeout(ctx, 3*time.Second)
			err = pool.Ping(pingCtx)
			cancel()
			if err == nil {
				return pool, nil
			}
			pool.Close()
		}
		lastErr = err
		log.Warn("postgres not ready yet; retrying", "attempt", attempt, "error", err)
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		case <-time.After(2 * time.Second):
		}
	}
	return nil, lastErr
}
