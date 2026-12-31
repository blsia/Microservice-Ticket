package cache

import (
	"context"
	"encoding/json"
	"log/slog"
	"time"

	"github.com/redis/go-redis/v9"
)

// Cache is a small Redis JSON cache scoped to one key prefix. Unlike the Java
// version (Spring Cache + JDK serialization), values are JSON and any Redis
// failure is logged and treated as a cache miss (fail-open).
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

func (c *Cache) GetJSON(ctx context.Context, key string, dest any) bool {
	raw, err := c.rdb.Get(ctx, c.key(key)).Bytes()
	if err != nil {
		if err != redis.Nil {
			c.log.Warn("redis get failed; treating as cache miss", "key", key, "error", err)
		}
		return false
	}
	if err := json.Unmarshal(raw, dest); err != nil {
		c.log.Warn("cached value is not valid JSON; evicting", "key", key, "error", err)
		c.rdb.Del(context.WithoutCancel(ctx), c.key(key))
		return false
	}
	return true
}

func (c *Cache) SetJSON(ctx context.Context, key string, value any) {
	raw, err := json.Marshal(value)
	if err != nil {
		c.log.Warn("failed to marshall cache value", "key", key, "error", err)
		return
	}
	if err := c.rdb.Set(ctx, c.key(key), raw, c.ttl).Err(); err != nil {
		c.log.Warn("redis set failed; continuing without cache", "key", key, "error", err)
	}
}

// InvalidateAll removes every key owned by this service (SCAN + DEL, never KEYS).
// event-java evicts specific cache names on mutations; event-go simply drops its
// whole prefix, which is correct for the same dataset size.
func (c *Cache) InvalidateAll(ctx context.Context) {
	ctx = context.WithoutCancel(ctx)
	var cursor uint64
	for {
		keys, next, err := c.rdb.Scan(ctx, cursor, c.prefix+":*", 100).Result()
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
