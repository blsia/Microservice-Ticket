package auth

import (
	"context"
	"crypto/rand"
	"crypto/rsa"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"math/big"
	"net/http"
	"net/http/httptest"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/golang-jwt/jwt/v5"
)

func discardLog() *slog.Logger { return slog.New(slog.NewTextHandler(io.Discard, nil)) }

// TestSlowKeycloakDoesNotAccumulateWaiters verifies that when the OIDC
// provider hangs, concurrent token checks share one bounded attempt: they
// return within the wait timeout instead of piling up behind a mutex for the
// full HTTP timeout, and subsequent requests use the cached failure.
func TestSlowKeycloakDoesNotAccumulateWaiters(t *testing.T) {
	var hits atomic.Int64
	release := make(chan struct{})
	kc := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		hits.Add(1)
		<-release
	}))
	defer func() {
		close(release)
		kc.Close()
	}()

	v := NewVerifier(kc.URL, discardLog())
	v.waitTimeout = 150 * time.Millisecond
	v.failureBackoff = 2 * time.Second

	const n = 50
	var wg sync.WaitGroup
	errs := make(chan error, n)
	start := time.Now()
	for i := 0; i < n; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			_, err := v.Verify(context.Background(), "token")
			errs <- err
		}()
	}
	wg.Wait()
	elapsed := time.Since(start)

	for i := 0; i < n; i++ {
		if err := <-errs; err == nil {
			t.Fatal("expected verification failure")
		}
	}
	if elapsed > 2*time.Second {
		t.Fatalf("requests queued behind slow Keycloak for %s", elapsed)
	}
	if got := hits.Load(); got != 1 {
		t.Fatalf("Keycloak hit %d times, want 1 shared singleflight attempt", got)
	}

	// While in backoff, later requests fail fast without touching the network.
	before := hits.Load()
	start = time.Now()
	if _, err := v.Verify(context.Background(), "token"); err == nil {
		t.Fatal("expected cached failure during backoff")
	}
	if time.Since(start) > 100*time.Millisecond {
		t.Fatalf("backoff did not fail fast: %s", time.Since(start))
	}
	if hits.Load() != before {
		t.Fatalf("backoff still hit Keycloak: %d -> %d", before, hits.Load())
	}
}

// TestConcurrentVerificationFetchesKeycloakOnceAndCachesToken checks the happy
// path: many concurrent cold requests trigger a single discovery/JWKS fetch and
// all verify successfully.
func TestConcurrentVerificationFetchesKeycloakOnceAndCachesToken(t *testing.T) {
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatalf("generate key: %v", err)
	}
	var discoveryHits, jwksHits atomic.Int64
	var kc *httptest.Server
	kc = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/.well-known/openid-configuration":
			discoveryHits.Add(1)
			_ = json.NewEncoder(w).Encode(map[string]string{"jwks_uri": kc.URL + "/certs"})
		case "/certs":
			jwksHits.Add(1)
			_ = json.NewEncoder(w).Encode(map[string]any{
				"keys": []map[string]string{{
					"kty": "RSA",
					"kid": "test",
					"use": "sig",
					"alg": "RS256",
					"n":   base64.RawURLEncoding.EncodeToString(key.PublicKey.N.Bytes()),
					"e":   base64.RawURLEncoding.EncodeToString(big.NewInt(int64(key.PublicKey.E)).Bytes()),
				}},
			})
		default:
			http.NotFound(w, r)
		}
	}))
	defer kc.Close()

	v := NewVerifier(kc.URL, discardLog())

	token := jwt.NewWithClaims(jwt.SigningMethodRS256, jwt.MapClaims{
		"sub": "11111111-1111-1111-1111-111111111111",
		"iss": kc.URL,
		"exp": time.Now().Add(time.Hour).Unix(),
	})
	token.Header["kid"] = "test"
	raw, err := token.SignedString(key)
	if err != nil {
		t.Fatalf("sign: %v", err)
	}

	const n = 30
	var wg sync.WaitGroup
	failures := make(chan error, n)
	for i := 0; i < n; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			claims, err := v.Verify(context.Background(), raw)
			if err != nil {
				failures <- err
				return
			}
			if claims.Subject != "11111111-1111-1111-1111-111111111111" {
				failures <- fmt.Errorf("unexpected subject %q", claims.Subject)
			}
		}()
	}
	wg.Wait()
	close(failures)
	for err := range failures {
		if err != nil {
			t.Fatalf("verify failed: %v", err)
		}
	}
	if got := discoveryHits.Load(); got != 1 {
		t.Fatalf("discovery fetched %d times, want 1", got)
	}
	if got := v.initCalls.Load(); got != 1 {
		t.Fatalf("init ran %d times, want 1", got)
	}
}
