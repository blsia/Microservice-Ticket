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
	"time"

	"github.com/MicahParks/keyfunc/v3"
	"github.com/golang-jwt/jwt/v5"
)

type Claims struct {
	Subject           string
	Email             string
	PreferredUsername string
	RawToken          string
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
// Initialization is lazy so the service can start before Keycloak is ready.
type Verifier struct {
	issuer string
	client *http.Client
	log    *slog.Logger

	mu sync.Mutex
	kf keyfunc.Keyfunc
}

func NewVerifier(issuer string, log *slog.Logger) *Verifier {
	return &Verifier{
		issuer: strings.TrimRight(issuer, "/"),
		client: &http.Client{Timeout: 5 * time.Second},
		log:    log,
	}
}

func (v *Verifier) init(ctx context.Context) (keyfunc.Keyfunc, error) {
	v.mu.Lock()
	defer v.mu.Unlock()
	if v.kf != nil {
		return v.kf, nil
	}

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

	// keyfunc keeps the JWKS cached and refreshes it automatically (e.g. on key rotation).
	kf, err := keyfunc.NewDefaultCtx(context.Background(), []string{discovery.JwksURI})
	if err != nil {
		return nil, fmt.Errorf("load JWKS %s: %w", discovery.JwksURI, err)
	}
	v.kf = kf
	v.log.Info("jwt verifier initialised", "issuer", v.issuer, "jwks_uri", discovery.JwksURI)
	return kf, nil
}

func (v *Verifier) Verify(ctx context.Context, rawToken string) (*Claims, error) {
	kf, err := v.init(ctx)
	if err != nil {
		return nil, err
	}
	mc := jwt.MapClaims{}
	token, err := jwt.ParseWithClaims(rawToken, mc, kf.Keyfunc,
		jwt.WithValidMethods([]string{"RS256"}),
		jwt.WithIssuer(v.issuer),
		jwt.WithExpirationRequired(),
		jwt.WithLeeway(30*time.Second),
	)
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
		RawToken:          rawToken,
	}, nil
}
