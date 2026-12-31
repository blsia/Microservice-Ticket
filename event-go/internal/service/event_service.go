package service

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"log/slog"
	"strings"
	"time"

	"github.com/google/uuid"

	"github.com/example/eventticketplatform/event-go/internal/apperr"
	"github.com/example/eventticketplatform/event-go/internal/client"
	"github.com/example/eventticketplatform/event-go/internal/model"
	"github.com/example/eventticketplatform/event-go/internal/repository"
)

// Cache is the subset of cache.Cache used by the service. Keys are scoped by
// a generation counter so invalidation never has to scan Redis.
type Cache interface {
	Generation(ctx context.Context) (gen uint64, ok bool)
	GetJSON(ctx context.Context, gen uint64, key string, dest any) bool
	SetJSON(ctx context.Context, gen uint64, key string, value any)
	InvalidateAll(ctx context.Context)
}

// Repository is the subset of repository.EventRepository used by the service.
type Repository interface {
	Create(ctx context.Context, e *model.Event) (*model.Event, error)
	Update(ctx context.Context, e *model.Event) (*model.Event, error)
	FindByID(ctx context.Context, id uuid.UUID) (*model.Event, error)
	FindPublishedByID(ctx context.Context, id uuid.UUID) (*model.Event, error)
	FindByIDAndOrganizer(ctx context.Context, id, organizerID uuid.UUID) (*model.Event, error)
	DeleteByIDAndOrganizer(ctx context.Context, id, organizerID uuid.UUID) error
	ListByOrganizer(ctx context.Context, organizerID uuid.UUID, q model.PageQuery) ([]model.Event, int64, error)
	ListPublished(ctx context.Context, q model.PageQuery) ([]model.Event, int64, error)
	SearchPublished(ctx context.Context, query string, q model.PageQuery) ([]model.Event, int64, error)
}

const (
	// MaxSearchQueryLength bounds the free-text q parameter so a client cannot
	// mint an unbounded number of cache keys.
	MaxSearchQueryLength = 100
	// MaxSortFields bounds the number of sort parameters per request.
	MaxSortFields = 5
)

// EventService holds the event domain business rules
// including the Redis cache behaviour, as methods on a plain struct.
type EventService struct {
	repo  Repository
	cache Cache
	users UserLookup
	log   *slog.Logger
}

// UserLookup is the subset of client.UserClient used by the service.
type UserLookup interface {
	GetUser(ctx context.Context, bearerToken string, userID uuid.UUID) client.User
}

func NewEventService(repo Repository, cache Cache, users UserLookup, log *slog.Logger) *EventService {
	return &EventService{repo: repo, cache: cache, users: users, log: log}
}

func (s *EventService) Create(ctx context.Context, organizerID uuid.UUID, req model.CreateEventRequest, bearerToken string) (*model.Event, error) {
	// Same behaviour as the Java service: call user-service to validate the
	// organizer, but the "unknown" fallback means an outage does not block creation.
	s.users.GetUser(ctx, bearerToken, organizerID)

	now := time.Now().UTC().Truncate(time.Microsecond)
	event := &model.Event{
		ID:          uuid.New(),
		Name:        req.Name,
		Start:       *req.Start,
		End:         req.End,
		Venue:       req.Venue,
		SalesStart:  req.SalesStart,
		SalesEnd:    req.SalesEnd,
		Status:      req.Status,
		OrganizerID: organizerID,
		CreatedAt:   model.LocalDateTime{Time: now},
		UpdatedAt:   model.LocalDateTime{Time: now},
	}
	created, err := s.repo.Create(ctx, event)
	if err != nil {
		s.log.Error("failed to create event", "error", err)
		return nil, apperr.Internal("failed to create event")
	}
	s.cache.InvalidateAll(ctx)
	return created, nil
}

func (s *EventService) ListForOrganizer(ctx context.Context, organizerID uuid.UUID, q model.PageQuery) (model.Page[model.Event], error) {
	q, err := normalizePage(q)
	if err != nil {
		return model.Page[model.Event]{}, err
	}
	key := fmt.Sprintf("events:organizer:%s:%s", organizerID, pageKey(q))
	return s.cachedPage(ctx, key, q, func(ctx context.Context, q model.PageQuery) ([]model.Event, int64, error) {
		return s.repo.ListByOrganizer(ctx, organizerID, q)
	}, "failed to list events")
}

// GetForOrganizer is not cached (uses the repository directly).
func (s *EventService) GetForOrganizer(ctx context.Context, organizerID, id uuid.UUID) (*model.Event, error) {
	event, err := s.repo.FindByIDAndOrganizer(ctx, id, organizerID)
	if err != nil {
		s.log.Error("failed to load event", "eventId", id, "error", err)
		return nil, apperr.Internal("failed to load event")
	}
	if event == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	return event, nil
}

func (s *EventService) UpdateForOrganizer(ctx context.Context, organizerID, id uuid.UUID, req model.UpdateEventRequest) (*model.Event, error) {
	existing, err := s.repo.FindByIDAndOrganizer(ctx, id, organizerID)
	if err != nil {
		s.log.Error("failed to load event", "eventId", id, "error", err)
		return nil, apperr.Internal("failed to load event")
	}
	if existing == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	existing.Name = req.Name
	existing.Start = *req.Start
	existing.End = req.End
	existing.Venue = req.Venue
	existing.SalesStart = req.SalesStart
	existing.SalesEnd = req.SalesEnd
	existing.Status = req.Status
	existing.UpdatedAt = model.LocalDateTime{Time: time.Now().UTC().Truncate(time.Microsecond)}

	updated, err := s.repo.Update(ctx, existing)
	if err != nil {
		s.log.Error("failed to update event", "eventId", id, "error", err)
		return nil, apperr.Internal("failed to update event")
	}
	if updated == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	s.cache.InvalidateAll(ctx)
	return updated, nil
}

func (s *EventService) DeleteForOrganizer(ctx context.Context, organizerID, id uuid.UUID) error {
	if err := s.repo.DeleteByIDAndOrganizer(ctx, id, organizerID); err != nil {
		s.log.Error("failed to delete event", "eventId", id, "error", err)
		return apperr.Internal("failed to delete event")
	}
	// Java evicts the cache even when the event does not exist / is not owned.
	s.cache.InvalidateAll(ctx)
	return nil
}

func (s *EventService) ListPublished(ctx context.Context, q model.PageQuery) (model.Page[model.Event], error) {
	q, err := normalizePage(q)
	if err != nil {
		return model.Page[model.Event]{}, err
	}
	key := "events:published:" + pageKey(q)
	return s.cachedPage(ctx, key, q, s.repo.ListPublished, "failed to list published events")
}

// ValidateSearchQuery rejects search terms that would blow up the cache key
// space or query cost.
func ValidateSearchQuery(query string) error {
	trimmed := strings.TrimSpace(query)
	if len([]rune(trimmed)) > MaxSearchQueryLength {
		return apperr.BadRequest("Search query must not exceed %d characters", MaxSearchQueryLength)
	}
	return nil
}

func (s *EventService) SearchPublished(ctx context.Context, query string, q model.PageQuery) (model.Page[model.Event], error) {
	if err := ValidateSearchQuery(query); err != nil {
		return model.Page[model.Event]{}, err
	}
	q, err := normalizePage(q)
	if err != nil {
		return model.Page[model.Event]{}, err
	}
	normalizedQuery := normalizeSearchQuery(query)
	key := fmt.Sprintf("events:search:%s:%s", hashKey(normalizedQuery), pageKey(q))
	return s.cachedPage(ctx, key, q, func(ctx context.Context, q model.PageQuery) ([]model.Event, int64, error) {
		return s.repo.SearchPublished(ctx, normalizedQuery, q)
	}, "failed to search published events")
}

// GetPublished serves the public event detail. It shares the single
// "event:<id>" cache entry with GetByID and checks the status on every hit so
// a non-published event can never leak through the public endpoint.
func (s *EventService) GetPublished(ctx context.Context, id uuid.UUID) (*model.Event, error) {
	event, err := s.cachedEvent(ctx, eventKey(id), id, func(ctx context.Context) (*model.Event, error) {
		return s.repo.FindPublishedByID(ctx, id)
	})
	if err != nil {
		return nil, err
	}
	if event.Status != model.StatusPublished {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	return event, nil
}

// GetByID backs the internal endpoint used by ticket-service; cached like getById in Java.
func (s *EventService) GetByID(ctx context.Context, id uuid.UUID) (*model.Event, error) {
	return s.cachedEvent(ctx, eventKey(id), id, func(ctx context.Context) (*model.Event, error) {
		return s.repo.FindByID(ctx, id)
	})
}

func eventKey(id uuid.UUID) string { return "event:" + id.String() }

func (s *EventService) cachedPage(ctx context.Context, key string, q model.PageQuery,
	fetch func(context.Context, model.PageQuery) ([]model.Event, int64, error),
	errMsg string) (model.Page[model.Event], error) {
	gen, cacheable := s.cache.Generation(ctx)
	var cached model.Page[model.Event]
	if cacheable && s.cache.GetJSON(ctx, gen, key, &cached) {
		return cached, nil
	}
	events, total, err := fetch(ctx, q)
	if err != nil {
		s.log.Error(errMsg, "error", err)
		return model.Page[model.Event]{}, apperr.Internal("%s", errMsg)
	}
	page := model.NewPage(events, q.Page, q.Size, total, len(q.Sort) > 0)
	if cacheable {
		// Written under the generation observed before the fetch: if a mutation
		// bumped the generation meanwhile this lands in a retired namespace.
		s.cache.SetJSON(ctx, gen, key, page)
	}
	return page, nil
}

func (s *EventService) cachedEvent(ctx context.Context, key string, id uuid.UUID,
	fetch func(context.Context) (*model.Event, error)) (*model.Event, error) {
	// Read the generation BEFORE the fetch. A concurrent mutation that commits
	// during the fetch increments the counter, so whatever this reader writes
	// afterwards goes to a generation nobody reads again.
	gen, cacheable := s.cache.Generation(ctx)
	var cached model.Event
	if cacheable && s.cache.GetJSON(ctx, gen, key, &cached) {
		return &cached, nil
	}
	event, err := fetch(ctx)
	if err != nil {
		s.log.Error("failed to load event", "eventId", id, "error", err)
		return nil, apperr.Internal("failed to load event")
	}
	if event == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	if cacheable {
		s.cache.SetJSON(ctx, gen, key, event)
	}
	return event, nil
}

func normalizePage(q model.PageQuery) (model.PageQuery, error) {
	if len(q.Sort) > MaxSortFields {
		return q, apperr.BadRequest("Too many sort parameters (max %d)", MaxSortFields)
	}
	sorts, err := repository.NormalizeSort(q.Sort)
	if err != nil {
		return q, err
	}
	// Drop duplicates so "sort=name,asc&sort=name,asc&..." cannot grow SQL or keys.
	seen := make(map[string]struct{}, len(sorts))
	deduped := make([]model.Sort, 0, len(sorts))
	for _, sort := range sorts {
		sig := fmt.Sprintf("%s:%t", sort.Field, sort.Desc)
		if _, ok := seen[sig]; ok {
			continue
		}
		seen[sig] = struct{}{}
		deduped = append(deduped, sort)
	}
	q.Sort = deduped
	return q, nil
}

func normalizeSearchQuery(query string) string {
	return strings.ToLower(strings.TrimSpace(query))
}

func hashKey(value string) string {
	sum := sha256.Sum256([]byte(value))
	return hex.EncodeToString(sum[:])
}

func pageKey(q model.PageQuery) string {
	sortKey := "none"
	if len(q.Sort) > 0 {
		parts := make([]string, 0, len(q.Sort))
		for _, sort := range q.Sort {
			dir := "asc"
			if sort.Desc {
				dir = "desc"
			}
			parts = append(parts, sort.Field+","+dir)
		}
		sortKey = strings.Join(parts, ";")
	}
	return fmt.Sprintf("%d:%d:%s", q.Page, q.Size, sortKey)
}
