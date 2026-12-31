package cache

import (
	"context"
	"encoding/json"
	"fmt"
	"log/slog"
	"strconv"
	"time"

	"github.com/redis/go-redis/v9"
)

// Cache is a small Redis JSON cache scoped to one key prefix. Unlike the Java
// version (Spring Cache + JDK serialization), values are JSON and any Redis
// failure is logged and treated as a cache miss (fail-open).
//
// Invalidation uses a generation counter: every mutation INCRs
// "<prefix>:gen" and every cache key embeds the generation it was written
// under. A slow reader that missed before a mutation can only write into the
// old generation's namespace, which is never read again, so stale data can
// never be served after a mutation commits.
type Cache struct {
	rdb    *redis.Client
	prefix string
	ttl    time.Duration
	log    *slog.Logger
}

func New(rdb *redis.Client, prefix string, ttl time.Duration, log *slog.Logger) *Cache {
	return &Cache{rdb: rdb, prefix: prefix, ttl: ttl, log: log}
}

func (c *Cache) key(k string) string { return c.prefix + ":" + k }

func (c *Cache) generationKey() string { return c.key("gen") }

// Generation reads the current cache generation. ok=false means Redis could
// not be read; callers must then bypass the cache entirely (read-through to
// the database without writing a cache entry).
func (c *Cache) Generation(ctx context.Context) (gen uint64, ok bool) {
	raw, err := c.rdb.Get(ctx, c.generationKey()).Result()
	if err == redis.Nil {
		return 0, true
	}
	if err != nil {
		c.log.Warn("redis generation read failed; bypassing cache", "error", err)
		return 0, false
	}
	gen, err = strconv.ParseUint(raw, 10, 64)
	if err != nil {
		c.log.Warn("redis generation value is not a number; bypassing cache", "error", err)
		return 0, false
	}
	return gen, true
}

// scopedKey embeds the generation into the key so values written by readers
// from an older generation can never be read back.
func scopedKey(gen uint64, key string) string {
	return fmt.Sprintf("g%d:%s", gen, key)
}

func (c *Cache) GetJSON(ctx context.Context, gen uint64, key string, dest any) bool {
	redisKey := c.key(scopedKey(gen, key))
	raw, err := c.rdb.Get(ctx, redisKey).Bytes()
	if err != nil {
		if err != redis.Nil {
			c.log.Warn("redis get failed; treating as cache miss", "key", key, "error", err)
		}
		return false
	}
	if err := json.Unmarshal(raw, dest); err != nil {
		c.log.Warn("cached value is not valid JSON; evicting", "key", key, "error", err)
		c.rdb.Del(context.WithoutCancel(ctx), redisKey)
		return false
	}
	return true
}

func (c *Cache) SetJSON(ctx context.Context, gen uint64, key string, value any) {
	raw, err := json.Marshal(value)
	if err != nil {
		c.log.Warn("failed to marshall cache value", "key", key, "error", err)
		return
	}
	if err := c.rdb.Set(ctx, c.key(scopedKey(gen, key)), raw, c.ttl).Err(); err != nil {
		c.log.Warn("redis set failed; continuing without cache", "key", key, "error", err)
	}
}

// InvalidateAll advances the generation counter, atomically retiring every
// key written under previous generations. Old generation keys simply expire
// via TTL; no global SCAN is needed on the hot path.
func (c *Cache) InvalidateAll(ctx context.Context) {
	ctx = context.WithoutCancel(ctx)
	if err := c.rdb.Incr(ctx, c.generationKey()).Err(); err != nil {
		c.log.Warn("redis generation increment failed; falling back to SCAN invalidation", "error", err)
		c.invalidateByScan(ctx)
	}
}

// invalidateByScan is only a best-effort fallback for when INCR fails.
func (c *Cache) invalidateByScan(ctx context.Context) {
	var cursor uint64
	for {
		keys, next, err := c.rdb.Scan(ctx, cursor, c.prefix+":g*", 100).Result()
		if err != nil {
			c.log.Warn("redis scan failed; cache not invalidated", "error", err)
			return
		}
		if len(keys) > 0 {
			if err := c.rdb.Del(ctx, keys...).Err(); err != nil {
				c.log.Warn("redis del failed; cache not fully invalidated", "error", err)
				return
			}
		}
		cursor = next
		if cursor == 0 {
			return
		}
	}
}
