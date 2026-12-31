package auth

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/MicahParks/keyfunc/v3"
	"github.com/golang-jwt/jwt/v5"
	"golang.org/x/sync/singleflight"
)

type Claims struct {
	Subject           string
	Email             string
	PreferredUsername string
	Roles             []string
	RawToken          string
}

// HasRole reports whether the token carries at least one of the given roles
// (case-insensitive, matching Spring Security's ROLE_ extraction).
func (c *Claims) HasRole(roles ...string) bool {
	if c == nil {
		return false
	}
	for _, want := range roles {
		for _, have := range c.Roles {
			if strings.EqualFold(have, want) {
				return true
			}
		}
	}
	return false
}

type contextKey struct{}

func WithClaims(ctx context.Context, c *Claims) context.Context {
	return context.WithValue(ctx, contextKey{}, c)
}

func ClaimsFromContext(ctx context.Context) *Claims {
	c, _ := ctx.Value(contextKey{}).(*Claims)
	return c
}

// Verifier validates Keycloak-issued JWTs (RS256) against the issuer's OIDC
// discovery document + JWKS, mirroring Spring's oauth2ResourceServer().jwt().
//
// Initialization is lazy and non-blocking for the request path: network
// fetches happen at most once at a time (singleflight), never while holding a
// mutex, and failures are cached for a short backoff so an unavailable
// Keycloak cannot pile up goroutines or hammer it on every request.
type Verifier struct {
	issuer string
	secret []byte
	client *http.Client
	log    *slog.Logger

	// initTimeout bounds a single discovery + JWKS fetch attempt.
	initTimeout time.Duration
	// failureBackoff is how long a failed attempt is remembered before the
	// next request is allowed to retry.
	failureBackoff time.Duration
	// waitTimeout bounds how long a request waits for another request's
	// in-flight initialization.
	waitTimeout time.Duration

	sf singleflight.Group

	mu          sync.RWMutex
	kf          keyfunc.Keyfunc
	lastErr     error
	lastFailure time.Time

	initCalls atomic.Int64 // observability/tests: number of network fetch attempts
}

func NewVerifier(issuer string, log *slog.Logger) *Verifier {
	return &Verifier{
		issuer:         strings.TrimRight(issuer, "/"),
		client:         &http.Client{Timeout: 5 * time.Second},
		log:            log,
		initTimeout:    4 * time.Second,
		failureBackoff: 2 * time.Second,
		waitTimeout:    2 * time.Second,
	}
}

// SetSecret configures HS256 shared-secret verification (used when Keycloak
// is replaced by user-service's self-issued JWTs).
func (v *Verifier) SetSecret(secret string) {
	v.secret = []byte(secret)
}

// Keyfunc returns the current verifier keyfunc, initializing it if needed.
// Concurrent callers share one in-flight attempt; a caller never waits longer
// than waitTimeout and never blocks on a mutex during network I/O.
func (v *Verifier) keyfunc(ctx context.Context) (keyfunc.Keyfunc, error) {
	v.mu.RLock()
	kf := v.kf
	v.mu.RUnlock()
	if kf != nil {
		return kf, nil
	}

	v.mu.RLock()
	lastErr, lastFailure := v.lastErr, v.lastFailure
	v.mu.RUnlock()
	if lastErr != nil && time.Since(lastFailure) < v.failureBackoff {
		return nil, lastErr
	}

	ch := v.sf.DoChan("init", func() (any, error) {
		attemptCtx, cancel := context.WithTimeout(context.WithoutCancel(ctx), v.initTimeout)
		defer cancel()
		return v.init(attemptCtx)
	})

	// DoChan hands every waiter the same result; wait with a bounded timeout so
	// a slow Keycloak latches the request off instead of stacking goroutines.
	timer := time.NewTimer(v.waitTimeout)
	defer timer.Stop()
	select {
	case res := <-ch:
		if res.Err != nil {
			return nil, res.Err
		}
		return res.Val.(keyfunc.Keyfunc), nil
	case <-timer.C:
		// Remember the timeout so requests arriving right after fail fast
		// instead of each waiting another full waitTimeout for the same
		// hanging provider.
		timeoutErr := errors.New("jwt verifier initialization timed out")
		v.mu.Lock()
		v.lastErr = timeoutErr
		v.lastFailure = time.Now()
		v.mu.Unlock()
		return nil, timeoutErr
	case <-ctx.Done():
		return nil, ctx.Err()
	}
}

// init performs the actual network fetch. singleflight guarantees only one
// goroutine runs it at a time; it does not hold mu while doing network I/O.
func (v *Verifier) init(ctx context.Context) (keyfunc.Keyfunc, error) {
	v.mu.RLock()
	if v.kf != nil {
		kf := v.kf
		v.mu.RUnlock()
		return kf, nil
	}
	v.mu.RUnlock()

	v.initCalls.Add(1)

	kf, err := v.fetchKeyfunc(ctx)
	if err != nil {
		v.mu.Lock()
		v.lastErr = err
		v.lastFailure = time.Now()
		v.mu.Unlock()
		v.log.Warn("jwt verifier initialization failed; backing off", "error", err, "backoff", v.failureBackoff)
		return nil, err
	}

	v.mu.Lock()
	v.kf = kf
	v.lastErr = nil
	v.mu.Unlock()
	return kf, nil
}

func (v *Verifier) fetchKeyfunc(ctx context.Context) (keyfunc.Keyfunc, error) {
	discoveryURL := v.issuer + "/.well-known/openid-configuration"
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, discoveryURL, nil)
	if err != nil {
		return nil, err
	}
	resp, err := v.client.Do(req)
	if err != nil {
		return nil, fmt.Errorf("fetch OIDC discovery: %w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("OIDC discovery %s returned status %d", discoveryURL, resp.StatusCode)
	}
	var discovery struct {
		JwksURI string `json:"jwks_uri"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&discovery); err != nil {
		return nil, fmt.Errorf("decode OIDC discovery: %w", err)
	}
	if discovery.JwksURI == "" {
		return nil, errors.New("OIDC discovery document has no jwks_uri")
	}

	// keyfunc keeps the JWKS cached and refreshes it automatically in the
	// background (e.g. on key rotation), never on the request's critical path.
	kf, err := keyfunc.NewDefaultCtx(context.Background(), []string{discovery.JwksURI})
	if err != nil {
		return nil, fmt.Errorf("load JWKS %s: %w", discovery.JwksURI, err)
	}
	v.log.Info("jwt verifier initialised", "issuer", v.issuer, "jwks_uri", discovery.JwksURI)
	return kf, nil
}

func (v *Verifier) Verify(ctx context.Context, rawToken string) (*Claims, error) {
	mc := jwt.MapClaims{}
	var token *jwt.Token
	var err error
	if len(v.secret) > 0 {
		token, err = jwt.ParseWithClaims(rawToken, mc, func(t *jwt.Token) (any, error) {
			return v.secret, nil
		},
			jwt.WithValidMethods([]string{"HS256"}),
			jwt.WithExpirationRequired(),
			jwt.WithLeeway(30*time.Second),
		)
	} else {
		kf, kerr := v.keyfunc(ctx)
		if kerr != nil {
			return nil, kerr
		}
		token, err = jwt.ParseWithClaims(rawToken, mc, kf.Keyfunc,
			jwt.WithValidMethods([]string{"RS256"}),
			jwt.WithIssuer(v.issuer),
			jwt.WithExpirationRequired(),
			jwt.WithLeeway(30*time.Second),
		)
	}
	if err != nil {
		return nil, err
	}
	if !token.Valid {
		return nil, errors.New("token is not valid")
	}
	sub, _ := mc["sub"].(string)
	if sub == "" {
		return nil, errors.New("token has no sub claim")
	}
	email, _ := mc["email"].(string)
	preferredUsername, _ := mc["preferred_username"].(string)
	return &Claims{
		Subject:           sub,
		Email:             email,
		PreferredUsername: preferredUsername,
		Roles:             extractRoles(mc),
		RawToken:          rawToken,
	}, nil
}

func extractRoles(mc jwt.MapClaims) []string {
	seen := make(map[string]struct{})
	var roles []string
	add := func(list any) {
		items, ok := list.([]any)
		if !ok {
			return
		}
		for _, item := range items {
			if s, ok := item.(string); ok && s != "" {
				upper := strings.ToUpper(s)
				if _, exists := seen[upper]; !exists {
					seen[upper] = struct{}{}
					roles = append(roles, upper)
				}
			}
		}
	}
	if ra, ok := mc["realm_access"].(map[string]any); ok {
		add(ra["roles"])
	}
	if res, ok := mc["resource_access"].(map[string]any); ok {
		for _, client := range res {
			if cm, ok := client.(map[string]any); ok {
				add(cm["roles"])
			}
		}
	}
	return roles
}
