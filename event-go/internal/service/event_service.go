package service

import (
	"context"
	"fmt"
	"log/slog"
	"strings"
	"time"

	"github.com/google/uuid"

	"github.com/example/eventticketplatform/event-go/internal/apperr"
	"github.com/example/eventticketplatform/event-go/internal/cache"
	"github.com/example/eventticketplatform/event-go/internal/client"
	"github.com/example/eventticketplatform/event-go/internal/model"
	"github.com/example/eventticketplatform/event-go/internal/repository"
)

// EventService holds the same business rules as event-java's EventServiceImpl
// (including the Redis cache behaviour), but as methods on a plain struct.
type EventService struct {
	repo  *repository.EventRepository
	cache *cache.Cache
	users *client.UserClient
	log   *slog.Logger
}

func NewEventService(repo *repository.EventRepository, cache *cache.Cache, users *client.UserClient, log *slog.Logger) *EventService {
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
		return nil, apperr.Internal("failed to create event: %v", err)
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
	var cached model.Page[model.Event]
	if s.cache.GetJSON(ctx, key, &cached) {
		return cached, nil
	}
	events, total, err := s.repo.ListByOrganizer(ctx, organizerID, q)
	if err != nil {
		return model.Page[model.Event]{}, apperr.Internal("failed to list events: %v", err)
	}
	page := model.NewPage(events, q.Page, q.Size, total, len(q.Sort) > 0)
	s.cache.SetJSON(ctx, key, page)
	return page, nil
}

// GetForOrganizer is not cached, matching event-java (getForOrganizer uses the repository directly).
func (s *EventService) GetForOrganizer(ctx context.Context, organizerID, id uuid.UUID) (*model.Event, error) {
	event, err := s.repo.FindByIDAndOrganizer(ctx, id, organizerID)
	if err != nil {
		return nil, apperr.Internal("failed to load event: %v", err)
	}
	if event == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	return event, nil
}

func (s *EventService) UpdateForOrganizer(ctx context.Context, organizerID, id uuid.UUID, req model.UpdateEventRequest) (*model.Event, error) {
	existing, err := s.repo.FindByIDAndOrganizer(ctx, id, organizerID)
	if err != nil {
		return nil, apperr.Internal("failed to load event: %v", err)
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
		return nil, apperr.Internal("failed to update event: %v", err)
	}
	if updated == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	s.cache.InvalidateAll(ctx)
	return updated, nil
}

func (s *EventService) DeleteForOrganizer(ctx context.Context, organizerID, id uuid.UUID) error {
	if err := s.repo.DeleteByIDAndOrganizer(ctx, id, organizerID); err != nil {
		return apperr.Internal("failed to delete event: %v", err)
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
	var cached model.Page[model.Event]
	if s.cache.GetJSON(ctx, key, &cached) {
		return cached, nil
	}
	events, total, err := s.repo.ListPublished(ctx, q)
	if err != nil {
		return model.Page[model.Event]{}, apperr.Internal("failed to list published events: %v", err)
	}
	page := model.NewPage(events, q.Page, q.Size, total, len(q.Sort) > 0)
	s.cache.SetJSON(ctx, key, page)
	return page, nil
}

func (s *EventService) SearchPublished(ctx context.Context, query string, q model.PageQuery) (model.Page[model.Event], error) {
	q, err := normalizePage(q)
	if err != nil {
		return model.Page[model.Event]{}, err
	}
	key := fmt.Sprintf("events:search:%s:%s", strings.ToLower(strings.TrimSpace(query)), pageKey(q))
	var cached model.Page[model.Event]
	if s.cache.GetJSON(ctx, key, &cached) {
		return cached, nil
	}
	events, total, err := s.repo.SearchPublished(ctx, query, q)
	if err != nil {
		return model.Page[model.Event]{}, apperr.Internal("failed to search published events: %v", err)
	}
	page := model.NewPage(events, q.Page, q.Size, total, len(q.Sort) > 0)
	s.cache.SetJSON(ctx, key, page)
	return page, nil
}

func (s *EventService) GetPublished(ctx context.Context, id uuid.UUID) (*model.Event, error) {
	key := "event:pub:" + id.String()
	var cached model.Event
	if s.cache.GetJSON(ctx, key, &cached) {
		return &cached, nil
	}
	event, err := s.repo.FindPublishedByID(ctx, id)
	if err != nil {
		return nil, apperr.Internal("failed to load event: %v", err)
	}
	if event == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	s.cache.SetJSON(ctx, key, event)
	return event, nil
}

// GetByID backs the internal endpoint used by ticket-service; cached like getById in Java.
func (s *EventService) GetByID(ctx context.Context, id uuid.UUID) (*model.Event, error) {
	key := "event:any:" + id.String()
	var cached model.Event
	if s.cache.GetJSON(ctx, key, &cached) {
		return &cached, nil
	}
	event, err := s.repo.FindByID(ctx, id)
	if err != nil {
		return nil, apperr.Internal("failed to load event: %v", err)
	}
	if event == nil {
		return nil, apperr.NotFound("Event not found: %s", id)
	}
	s.cache.SetJSON(ctx, key, event)
	return event, nil
}

func normalizePage(q model.PageQuery) (model.PageQuery, error) {
	sorts, err := repository.NormalizeSort(q.Sort)
	if err != nil {
		return q, err
	}
	q.Sort = sorts
	return q, nil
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
