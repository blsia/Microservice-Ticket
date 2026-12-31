package cache

import (
	"context"
	"io"
	"log/slog"
	"testing"
	"time"

	"github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
)

func newTestCache(t *testing.T) (*Cache, *miniredis.Miniredis) {
	t.Helper()
	mr := miniredis.RunT(t)
	rdb := redis.NewClient(&redis.Options{Addr: mr.Addr()})
	t.Cleanup(func() { _ = rdb.Close() })
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	return New(rdb, "event-go", 5*time.Minute, log), mr
}

func TestGenerationBumpsOnInvalidate(t *testing.T) {
	c, _ := newTestCache(t)
	ctx := context.Background()

	gen, ok := c.Generation(ctx)
	if !ok || gen != 0 {
		t.Fatalf("initial generation = %d, ok=%v; want 0, true", gen, ok)
	}
	c.InvalidateAll(ctx)
	gen, ok = c.Generation(ctx)
	if !ok || gen != 1 {
		t.Fatalf("generation after invalidate = %d, ok=%v; want 1, true", gen, ok)
	}
}

// TestSlowReaderCannotWriteStaleValueAfterMutation reproduces the race:
// a reader misses, loads the old value, a mutation commits and invalidates,
// and only then does the slow reader write to the cache. The stale value must
// never be readable afterwards.
func TestSlowReaderCannotWriteStaleValueAfterMutation(t *testing.T) {
	c, mr := newTestCache(t)
	ctx := context.Background()
	const key = "event:abc"

	// Slow reader observes the generation BEFORE its (slow) database read.
	oldGen, ok := c.Generation(ctx)
	if !ok {
		t.Fatal("generation unavailable")
	}
	var miss map[string]string
	if c.GetJSON(ctx, oldGen, key, &miss) {
		t.Fatal("unexpected cache hit on cold cache")
	}

	// Meanwhile a writer mutates and invalidates.
	c.InvalidateAll(ctx)

	// Slow reader finally finishes with the old snapshot and writes it.
	c.SetJSON(ctx, oldGen, key, map[string]string{"name": "stale"})

	// Every subsequent reader resolves the new generation and must miss.
	newGen, ok := c.Generation(ctx)
	if !ok || newGen <= oldGen {
		t.Fatalf("generation did not advance: old=%d new=%d", oldGen, newGen)
	}
	var got map[string]string
	if c.GetJSON(ctx, newGen, key, &got) {
		t.Fatalf("stale value leaked after invalidation: %v", got)
	}

	// The stale entry lives in a retired namespace and expires via TTL, so it
	// must not be touched by any current-generation reader.
	if !mr.Exists("event-go:g0:event:abc") {
		t.Fatal("expected slow reader to have written under the old generation key")
	}
	if mr.Exists("event-go:g1:event:abc") {
		t.Fatal("new generation must not contain the stale value")
	}
}

func TestInvalidateAllRetiresKeysWithoutDeletingThem(t *testing.T) {
	c, mr := newTestCache(t)
	ctx := context.Background()
	c.SetJSON(ctx, 0, "event:1", map[string]string{"name": "a"})

	c.InvalidateAll(ctx)

	gen, _ := c.Generation(ctx)
	if gen != 1 {
		t.Fatalf("generation = %d, want 1", gen)
	}
	var v map[string]string
	if c.GetJSON(ctx, gen, "event:1", &v) {
		t.Fatal("old-generation key must not be visible in new generation")
	}
	// Old-generation keys are not SCANned/deleted on the write path; they
	// simply become unreachable and expire via TTL.
	if !mr.Exists("event-go:g0:event:1") {
		t.Fatal("old generation keys should expire naturally, not be deleted")
	}
}
