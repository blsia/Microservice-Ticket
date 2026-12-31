package service

import (
	"context"
	"errors"
	"io"
	"log/slog"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/alicebob/miniredis/v2"
	"github.com/google/uuid"
	"github.com/redis/go-redis/v9"

	"github.com/example/eventticketplatform/event-go/internal/apperr"
	"github.com/example/eventticketplatform/event-go/internal/cache"
	"github.com/example/eventticketplatform/event-go/internal/model"
)

// fakeRepo is an in-memory Repository whose FindByID can be blocked to
// simulate a slow database read.
type fakeRepo struct {
	mu       sync.Mutex
	events   map[uuid.UUID]*model.Event
	onFindID func(id uuid.UUID) // optional hook called before returning from FindByID
}

func newFakeRepo(events ...*model.Event) *fakeRepo {
	r := &fakeRepo{events: make(map[uuid.UUID]*model.Event)}
	for _, e := range events {
		cp := *e
		r.events[e.ID] = &cp
	}
	return r
}

func (r *fakeRepo) get(id uuid.UUID) *model.Event {
	r.mu.Lock()
	defer r.mu.Unlock()
	e, ok := r.events[id]
	if !ok {
		return nil
	}
	cp := *e
	return &cp
}

func (r *fakeRepo) Create(_ context.Context, e *model.Event) (*model.Event, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	cp := *e
	r.events[e.ID] = &cp
	out := *e
	return &out, nil
}

func (r *fakeRepo) Update(_ context.Context, e *model.Event) (*model.Event, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	if _, ok := r.events[e.ID]; !ok {
		return nil, nil
	}
	cp := *e
	r.events[e.ID] = &cp
	out := *e
	return &out, nil
}

func (r *fakeRepo) FindByID(_ context.Context, id uuid.UUID) (*model.Event, error) {
	if r.onFindID != nil {
		r.onFindID(id)
	}
	return r.get(id), nil
}

func (r *fakeRepo) FindPublishedByID(_ context.Context, id uuid.UUID) (*model.Event, error) {
	e := r.get(id)
	if e == nil || e.Status != model.StatusPublished {
		return nil, nil
	}
	return e, nil
}

func (r *fakeRepo) FindByIDAndOrganizer(_ context.Context, id, organizerID uuid.UUID) (*model.Event, error) {
	e := r.get(id)
	if e == nil || e.OrganizerID != organizerID {
		return nil, nil
	}
	return e, nil
}

func (r *fakeRepo) DeleteByIDAndOrganizer(_ context.Context, id, organizerID uuid.UUID) error {
	r.mu.Lock()
	defer r.mu.Unlock()
	if e, ok := r.events[id]; ok && e.OrganizerID == organizerID {
		delete(r.events, id)
	}
	return nil
}

func (r *fakeRepo) ListByOrganizer(_ context.Context, organizerID uuid.UUID, _ model.PageQuery) ([]model.Event, int64, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	var out []model.Event
	for _, e := range r.events {
		if e.OrganizerID == organizerID {
			out = append(out, *e)
		}
	}
	return out, int64(len(out)), nil
}

func (r *fakeRepo) ListPublished(_ context.Context, _ model.PageQuery) ([]model.Event, int64, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	var out []model.Event
	for _, e := range r.events {
		if e.Status == model.StatusPublished {
			out = append(out, *e)
		}
	}
	return out, int64(len(out)), nil
}

func (r *fakeRepo) SearchPublished(_ context.Context, query string, q model.PageQuery) ([]model.Event, int64, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	var out []model.Event
	for _, e := range r.events {
		if e.Status == model.StatusPublished && strings.Contains(strings.ToLower(e.Name), strings.ToLower(query)) {
			out = append(out, *e)
		}
	}
	return out, int64(len(out)), nil
}

func newTestService(t *testing.T, repo Repository) (*EventService, *miniredis.Miniredis) {
	t.Helper()
	mr := miniredis.RunT(t)
	rdb := redis.NewClient(&redis.Options{Addr: mr.Addr()})
	t.Cleanup(func() { _ = rdb.Close() })
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	c := cache.New(rdb, "event-go", 5*time.Minute, log)
	return NewEventService(repo, c, nil, log), mr
}

func sampleEvent(status model.EventStatus) *model.Event {
	now := model.LocalDateTime{Time: time.Now().UTC()}
	return &model.Event{
		ID:          uuid.New(),
		Name:        "Concert",
		Start:       now,
		Venue:       "Hall",
		Status:      status,
		OrganizerID: uuid.New(),
		CreatedAt:   now,
		UpdatedAt:   now,
	}
}

func updateReq(e *model.Event) model.UpdateEventRequest {
	id := e.ID
	return model.UpdateEventRequest{
		ID:     &id,
		Name:   e.Name,
		Start:  &e.Start,
		Venue:  e.Venue,
		Status: e.Status,
	}
}

// Scenario from the audit: a reader misses the cache, loads the OLD event,
// pauses; an organizer cancels the event (update + invalidate); the reader
// resumes and writes its stale snapshot. A later GetByID (used by
// ticket-service to check PUBLISHED) must see the cancelled state.
func TestSlowReaderCannotResurrectCancelledEventInCache(t *testing.T) {
	event := sampleEvent(model.StatusPublished)
	repo := newFakeRepo(event)

	readerStarted := make(chan struct{})
	releaseReader := make(chan struct{})
	var hookOnce sync.Once
	repo.onFindID = func(id uuid.UUID) {
		if id == event.ID {
			hookOnce.Do(func() {
				close(readerStarted)
				<-releaseReader
			})
		}
	}
	svc, _ := newTestService(t, repo)

	type result struct {
		ev  *model.Event
		err error
	}
	readerDone := make(chan result, 1)
	go func() {
		ev, err := svc.GetByID(context.Background(), event.ID)
		readerDone <- result{ev, err}
	}()

	<-readerStarted

	// Organizer cancels the event and commits; cache generation is bumped.
	cancelled := *event
	cancelled.Status = model.StatusCancelled
	if _, err := svc.UpdateForOrganizer(context.Background(), event.OrganizerID, event.ID, updateReq(&cancelled)); err != nil {
		t.Fatalf("update: %v", err)
	}

	// Slow reader now finishes its stale read and writes it to the cache.
	close(releaseReader)
	res := <-readerDone
	if res.err != nil {
		t.Fatalf("slow reader: %v", res.err)
	}

	fresh, err := svc.GetByID(context.Background(), event.ID)
	if err != nil {
		t.Fatalf("GetByID after mutation: %v", err)
	}
	if fresh.Status != model.StatusCancelled {
		t.Fatalf("stale event served after cancellation: status=%s, want CANCELLED", fresh.Status)
	}
}

func TestGetPublishedDoesNotLeakDraftFromSharedCache(t *testing.T) {
	event := sampleEvent(model.StatusDraft)
	repo := newFakeRepo(event)
	svc, _ := newTestService(t, repo)
	ctx := context.Background()

	// Internal endpoint caches the draft under the shared single key.
	internal, err := svc.GetByID(ctx, event.ID)
	if err != nil {
		t.Fatalf("GetByID: %v", err)
	}
	if internal.Status != model.StatusDraft {
		t.Fatalf("internal status = %s, want DRAFT", internal.Status)
	}

	// Public endpoint must not return the cached draft.
	if _, err := svc.GetPublished(ctx, event.ID); err == nil {
		t.Fatal("GetPublished leaked a cached DRAFT event")
	}

	// Once cached through either path, GetPublished must keep rejecting drafts.
	if _, err := svc.GetPublished(ctx, event.ID); err == nil {
		t.Fatal("GetPublished leaked a DRAFT event on second call")
	}
}

func TestPublishedAndInternalShareOneCacheKey(t *testing.T) {
	event := sampleEvent(model.StatusPublished)
	repo := newFakeRepo(event)
	svc, mr := newTestService(t, repo)
	ctx := context.Background()

	if _, err := svc.GetByID(ctx, event.ID); err != nil {
		t.Fatalf("GetByID: %v", err)
	}
	before := mr.Keys()
	if len(before) != 1 {
		t.Fatalf("expected exactly one cache key after GetByID, got %v", before)
	}

	if _, err := svc.GetPublished(ctx, event.ID); err != nil {
		t.Fatalf("GetPublished: %v", err)
	}
	after := mr.Keys()
	if len(after) != 1 {
		t.Fatalf("expected GetPublished to reuse the single event key, got keys %v", after)
	}
	if after[0] != before[0] {
		t.Fatalf("keys differ: %q vs %q", before[0], after[0])
	}
	if strings.Contains(after[0], "event:pub:") || strings.Contains(after[0], "event:any:") {
		t.Fatalf("old per-view key prefix still used: %s", after[0])
	}
}

func TestGetPublishedRejectsCachedDraft(t *testing.T) {
	event := sampleEvent(model.StatusDraft)
	repo := newFakeRepo(event)
	svc, _ := newTestService(t, repo)

	// Simulate a draft row that raced into the shared key (e.g. cached by the
	// internal endpoint before the status changed in the database).
	if _, err := svc.GetByID(context.Background(), event.ID); err != nil {
		t.Fatalf("GetByID: %v", err)
	}
	if _, err := svc.GetPublished(context.Background(), event.ID); err == nil {
		t.Fatal("GetPublished returned a DRAFT event from cache")
	}
}

func TestSearchQueryValidationAndHashedKeys(t *testing.T) {
	event := sampleEvent(model.StatusPublished)
	event.Name = "Jazz Night"
	repo := newFakeRepo(event)
	svc, mr := newTestService(t, repo)
	ctx := context.Background()

	if _, err := svc.SearchPublished(ctx, "jazz", model.PageQuery{Page: 0, Size: 20}); err != nil {
		t.Fatalf("search: %v", err)
	}
	keys := mr.Keys()
	if len(keys) != 1 {
		t.Fatalf("expected one cache key, got %v", keys)
	}
	// Raw query must not appear in the key; the key is a SHA-256 of the normalized query.
	if strings.Contains(strings.ToLower(keys[0]), "jazz") {
		t.Fatalf("raw search query leaked into cache key: %s", keys[0])
	}
	if !strings.Contains(keys[0], "events:search:") {
		t.Fatalf("unexpected search key shape: %s", keys[0])
	}

	// Case/whitespace-normalized queries share the same cache entry.
	if _, err := svc.SearchPublished(ctx, "  JAZZ ", model.PageQuery{Page: 0, Size: 20}); err != nil {
		t.Fatalf("normalized search: %v", err)
	}
	if got := len(mr.Keys()); got != 1 {
		t.Fatalf("normalized query created a new key: %v", mr.Keys())
	}

	// Over-long queries are rejected before touching Redis.
	_, err := svc.SearchPublished(ctx, strings.Repeat("a", MaxSearchQueryLength+1), model.PageQuery{Page: 0, Size: 20})
	var appErr *apperr.Error
	if !errors.As(err, &appErr) || appErr.Status != 400 {
		t.Fatalf("expected 400 for over-long query, got %v", err)
	}
}

func TestSortParametersAreBoundedAndDeduplicated(t *testing.T) {
	event := sampleEvent(model.StatusPublished)
	repo := newFakeRepo(event)
	svc, _ := newTestService(t, repo)
	ctx := context.Background()

	tooMany := make([]model.Sort, 0, MaxSortFields+1)
	for i := 0; i < MaxSortFields+1; i++ {
		tooMany = append(tooMany, model.Sort{Field: "name"})
	}
	if _, err := svc.ListPublished(ctx, model.PageQuery{Page: 0, Size: 20, Sort: tooMany}); err == nil {
		t.Fatal("expected rejection for too many sort parameters")
	}

	dupes := []model.Sort{{Field: "name"}, {Field: "name"}, {Field: "name"}}
	if _, err := svc.ListPublished(ctx, model.PageQuery{Page: 0, Size: 20, Sort: dupes}); err != nil {
		t.Fatalf("deduped sort should succeed: %v", err)
	}
}
