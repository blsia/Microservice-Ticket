package client

import (
	"context"
	"encoding/json"
	"fmt"
	"log/slog"
	"net/http"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/sony/gobreaker/v2"

	"github.com/example/eventticketplatform/event-go/internal/eureka"
)

type User struct {
	ID    uuid.UUID `json:"id"`
	Name  string    `json:"name"`
	Email *string   `json:"email"`
}

// UserClient calls user-service (GET /api/v1/users/{id}) through Eureka
// discovery with a circuit breaker + fallback, mirroring the Java
// OpenFeign + Resilience4j + UserClientFallback behaviour.
type UserClient struct {
	fallbackURL string
	eureka      *eureka.Client
	cb          *gobreaker.CircuitBreaker[User]
	httpClient  *http.Client
	log         *slog.Logger
}

func NewUserClient(fallbackURL string, eurekaClient *eureka.Client, log *slog.Logger) *UserClient {
	cb := gobreaker.NewCircuitBreaker[User](gobreaker.Settings{
		Name:        "user-service",
		MaxRequests: 1,
		Interval:    10 * time.Second,
		Timeout:     10 * time.Second, // matches resilience4j waitDurationInOpenState
		ReadyToTrip: func(counts gobreaker.Counts) bool {
			return counts.ConsecutiveFailures >= 5
		},
		OnStateChange: func(name string, from, to gobreaker.State) {
			log.Warn("circuit breaker state changed", "name", name, "from", from.String(), "to", to.String())
		},
	})
	return &UserClient{
		fallbackURL: strings.TrimRight(fallbackURL, "/"),
		eureka:      eurekaClient,
		cb:          cb,
		httpClient:  &http.Client{Timeout: 2 * time.Second},
		log:         log,
	}
}

// GetUser returns the user from user-service. On any failure (timeout, non-2xx,
// open circuit breaker) it returns the same "unknown" fallback as the Java
// UserClientFallback, so event creation is not blocked by user-service outages.
func (c *UserClient) GetUser(ctx context.Context, bearerToken string, userID uuid.UUID) User {
	user, err := c.cb.Execute(func() (User, error) {
		baseURL := c.baseURL(ctx)
		endpoint := baseURL + "/api/v1/users/" + userID.String()
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
		if err != nil {
			return User{}, err
		}
		if bearerToken != "" {
			req.Header.Set("Authorization", "Bearer "+bearerToken)
		}
		req.Header.Set("Accept", "application/json")
		resp, err := c.httpClient.Do(req)
		if err != nil {
			return User{}, err
		}
		defer resp.Body.Close()
		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			return User{}, fmt.Errorf("user-service returned status %d", resp.StatusCode)
		}
		var u User
		if err := json.NewDecoder(resp.Body).Decode(&u); err != nil {
			return User{}, err
		}
		return u, nil
	})
	if err != nil {
		c.log.Warn("user-service call failed; using fallback", "userId", userID, "error", err)
		return User{ID: userID, Name: "unknown"}
	}
	return user
}

func (c *UserClient) baseURL(ctx context.Context) string {
	if c.eureka != nil {
		if resolved, err := c.eureka.Resolve(ctx, "USER-SERVICE"); err == nil && resolved != "" {
			return strings.TrimRight(resolved, "/")
		}
	}
	return c.fallbackURL
}
