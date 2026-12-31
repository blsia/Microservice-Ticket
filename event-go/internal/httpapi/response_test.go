package httpapi

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/alicebob/miniredis/v2"
	"github.com/google/uuid"
	"github.com/redis/go-redis/v9"

	"github.com/example/eventticketplatform/event-go/internal/apperr"
	"github.com/example/eventticketplatform/event-go/internal/auth"
	"github.com/example/eventticketplatform/event-go/internal/cache"
	"github.com/example/eventticketplatform/event-go/internal/model"
	"github.com/example/eventticketplatform/event-go/internal/service"
)

func discardLogger() *slog.Logger {
	return slog.New(slog.NewTextHandler(io.Discard, nil))
}

func decodeBody(t *testing.T, rec *httptest.ResponseRecorder) ErrorResponse {
	t.Helper()
	if ct := rec.Header().Get("Content-Type"); ct != "application/json" {
		t.Fatalf("content-type = %q, want application/json", ct)
	}
	body := rec.Body.String()
	for _, want := range []string{`"status"`, `"error"`, `"message"`, `"path"`} {
		if !strings.Contains(body, want) {
			t.Fatalf("response missing %s: %s", want, body)
		}
	}
	var out ErrorResponse
	if err := json.Unmarshal([]byte(body), &out); err != nil {
		t.Fatalf("decode response: %v (%s)", err, body)
	}
	return out
}

// TestInternalErrorsAreOpaque verifies every 5xx path answers with the fixed
// generic message, regardless of what the wrapped driver error contains.
func TestInternalErrorsAreOpaque(t *testing.T) {
	api := &API{log: discardLogger()}
	leaky := []error{
		apperr.Internal(`failed to create event: ERROR: duplicate key value violates unique constraint "events_pkey" (SQLSTATE 23505)`),
		apperr.Internal(`failed to load event: dial tcp 10.0.0.5:5432: connect: connection refused`),
		apperr.Internal(`failed to load event: ERROR: relation "events" does not exist`),
		errors.New(`pgx: host=event-db user=postgres password=postgres dbname=event_db`),
	}

	for _, err := range leaky {
		req := httptest.NewRequest(http.MethodGet, "/api/v1/published-events/abc", nil)
		rec := httptest.NewRecorder()
		api.handleError(rec, req, err)

		if rec.Code != http.StatusInternalServerError {
			t.Fatalf("status = %d, want 500", rec.Code)
		}
		body := rec.Body.String()
		out := decodeBody(t, rec)
		if out.Message != "Internal server error" {
			t.Fatalf("message = %q, want generic", out.Message)
		}
		for _, secret := range []string{"unique constraint", "events_pkey", "SQLSTATE", "dial tcp", "password", "relation", err.Error()} {
			if strings.Contains(body, secret) {
				t.Fatalf("500 response leaked %q: %s", secret, body)
			}
		}
	}
}

func TestClientErrorsKeepTheirMessage(t *testing.T) {
	api := &API{log: discardLogger()}
	req := httptest.NewRequest(http.MethodPost, "/api/v1/events", nil)
	rec := httptest.NewRecorder()
	api.handleError(rec, req, apperr.BadRequest("name must not be blank"))

	if rec.Code != http.StatusBadRequest {
		t.Fatalf("status = %d, want 400", rec.Code)
	}
	if got := decodeBody(t, rec).Message; got != "name must not be blank" {
		t.Fatalf("message = %q", got)
	}
}

func TestMalformedJSONReturnsGenericBadRequest(t *testing.T) {
	cases := []struct {
		name string
		body string
	}{
		{"broken syntax", `{"name": `},
		{"wrong field type", `{"start": {"not": "a string"}}`},
		{"wrong date-time type", `{"start": "not-a-date"}`},
		{"trailing garbage", `{"name":"a"}garbage`},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			api := &API{log: discardLogger()}
			var dst model.CreateEventRequest
			req := httptest.NewRequest(http.MethodPost, "/api/v1/events", strings.NewReader(tc.body))

			err := decodeJSON(httptest.NewRecorder(), req, &dst)
			if err == nil {
				t.Fatal("expected decode error")
			}

			// Handler must never use err.Error(): it contains Go type/struct names.
			mapped := api.badJSONError(req, err)
			var appErr *apperr.Error
			if !errors.As(mapped, &appErr) || appErr.Status != http.StatusBadRequest {
				t.Fatalf("mapped error = %v, want 400", mapped)
			}
			if appErr.Message != "Malformed JSON request" {
				t.Fatalf("message = %q, want generic Malformed JSON request", appErr.Message)
			}

			rec := httptest.NewRecorder()
			api.handleError(rec, req, mapped)
			if rec.Code != http.StatusBadRequest {
				t.Fatalf("status = %d, want 400", rec.Code)
			}
			body := rec.Body.String()
			for _, leak := range []string{"Go struct field", "UnmarshalTypeError", "json:", "CreateEventRequest", "LocalDateTime"} {
				if strings.Contains(body, leak) {
					t.Fatalf("response leaked %q: %s", leak, body)
				}
			}
		})
	}
}

// --- Handler-level tests with a fake repository ---

type failingRepo struct{ err error }

func (r failingRepo) Create(context.Context, *model.Event) (*model.Event, error) { return nil, r.err }
func (r failingRepo) Update(context.Context, *model.Event) (*model.Event, error) {
	return nil, r.err
}
func (r failingRepo) FindByID(context.Context, uuid.UUID) (*model.Event, error) {
	return nil, r.err
}
func (r failingRepo) FindPublishedByID(context.Context, uuid.UUID) (*model.Event, error) {
	return nil, r.err
}
func (r failingRepo) FindByIDAndOrganizer(context.Context, uuid.UUID, uuid.UUID) (*model.Event, error) {
	return nil, r.err
}
func (r failingRepo) DeleteByIDAndOrganizer(context.Context, uuid.UUID, uuid.UUID) error {
	return r.err
}
func (r failingRepo) ListByOrganizer(context.Context, uuid.UUID, model.PageQuery) ([]model.Event, int64, error) {
	return nil, 0, r.err
}
func (r failingRepo) ListPublished(context.Context, model.PageQuery) ([]model.Event, int64, error) {
	return nil, 0, r.err
}
func (r failingRepo) SearchPublished(context.Context, string, model.PageQuery) ([]model.Event, int64, error) {
	return nil, 0, r.err
}

func newFailingAPI(t *testing.T, repoErr error) *API {
	t.Helper()
	mr := miniredis.RunT(t)
	rdb := redis.NewClient(&redis.Options{Addr: mr.Addr()})
	t.Cleanup(func() { _ = rdb.Close() })
	log := discardLogger()
	c := cache.New(rdb, "event-go", time.Minute, log)
	svc := service.NewEventService(failingRepo{err: repoErr}, c, nil, log)
	return &API{svc: svc, log: log}
}

// A database failure behind a public GET must not surface SQLSTATE, table or
// constraint names to the caller.
func TestServiceDatabaseErrorIsNotLeakedThroughHandler(t *testing.T) {
	api := newFailingAPI(t, errors.New(`ERROR: relation "events" does not exist (SQLSTATE 42P01)`))

	req := httptest.NewRequest(http.MethodGet, "/api/v1/published-events/"+uuid.NewString(), nil)
	rec := httptest.NewRecorder()
	api.Router().ServeHTTP(rec, req)

	if rec.Code != http.StatusInternalServerError {
		t.Fatalf("status = %d, want 500", rec.Code)
	}
	out := decodeBody(t, rec)
	if out.Message != "Internal server error" {
		t.Fatalf("message = %q", out.Message)
	}
	for _, leak := range []string{"SQLSTATE", "relation", "does not exist", "42P01"} {
		if strings.Contains(out.Message, leak) {
			t.Fatalf("response leaked %q: %s", leak, out.Message)
		}
	}
}

// Malformed JSON on an organizer endpoint goes through updateEvent's real
// body-decoding path and must yield 400 with the generic message.
func TestUpdateEventWithMalformedJSONReturnsGeneric400(t *testing.T) {
	api := &API{log: discardLogger()}
	claims := &auth.Claims{Subject: uuid.NewString(), RawToken: "t"}
	req := httptest.NewRequest(http.MethodPut, "/api/v1/events/"+uuid.NewString(), strings.NewReader(`{"name": 42, "start": []}`))
	req = req.WithContext(auth.WithClaims(req.Context(), claims))
	req.SetPathValue("eventId", uuid.NewString())
	rec := httptest.NewRecorder()

	api.updateEvent(rec, req)

	if rec.Code != http.StatusBadRequest {
		t.Fatalf("status = %d, want 400; body=%s", rec.Code, rec.Body.String())
	}
	out := decodeBody(t, rec)
	if out.Message != "Malformed JSON request" {
		t.Fatalf("message = %q, want Malformed JSON request", out.Message)
	}
	body := rec.Body.String()
	for _, leak := range []string{"Go struct field", "cannot unmarshal", "UpdateEventRequest", "LocalDateTime"} {
		if strings.Contains(body, leak) {
			t.Fatalf("response leaked %q: %s", leak, body)
		}
	}
}

// The public detail endpoint must honour GetPublished's status guard: a draft
// cached by the internal path is never served publicly, even if the fake repo
// would return it on a direct FindByID.
func TestPublishedEventEndpointHidesDraft(t *testing.T) {
	now := model.LocalDateTime{Time: time.Now().UTC()}
	draft := &model.Event{ID: uuid.New(), Name: "Secret Draft", Start: now, Venue: "Hall", Status: model.StatusDraft, OrganizerID: uuid.New(), CreatedAt: now, UpdatedAt: now}
	mr := miniredis.RunT(t)
	rdb := redis.NewClient(&redis.Options{Addr: mr.Addr()})
	t.Cleanup(func() { _ = rdb.Close() })
	log := discardLogger()
	svc := service.NewEventService(&singleEventRepo{draft}, cache.New(rdb, "event-go", time.Minute, log), nil, log)
	api := &API{svc: svc, log: log}

	req := httptest.NewRequest(http.MethodGet, "/api/v1/published-events/"+draft.ID.String(), nil)
	rec := httptest.NewRecorder()
	api.Router().ServeHTTP(rec, req)

	if rec.Code != http.StatusNotFound {
		t.Fatalf("status = %d, want 404; body=%s", rec.Code, rec.Body.String())
	}
	if strings.Contains(rec.Body.String(), "Secret Draft") {
		t.Fatalf("draft event leaked: %s", rec.Body.String())
	}
}

// singleEventRepo returns its event from every read, including FindPublishedByID
// (simulating a stale row) so the handler's status guard is what is exercised.
type singleEventRepo struct{ event *model.Event }

func (r *singleEventRepo) Create(context.Context, *model.Event) (*model.Event, error) {
	return nil, errors.New("not implemented")
}
func (r *singleEventRepo) Update(context.Context, *model.Event) (*model.Event, error) {
	return nil, errors.New("not implemented")
}
func (r *singleEventRepo) FindByID(context.Context, uuid.UUID) (*model.Event, error) {
	return r.event, nil
}
func (r *singleEventRepo) FindPublishedByID(context.Context, uuid.UUID) (*model.Event, error) {
	return r.event, nil
}
func (r *singleEventRepo) FindByIDAndOrganizer(context.Context, uuid.UUID, uuid.UUID) (*model.Event, error) {
	return r.event, nil
}
func (r *singleEventRepo) DeleteByIDAndOrganizer(context.Context, uuid.UUID, uuid.UUID) error {
	return nil
}
func (r *singleEventRepo) ListByOrganizer(context.Context, uuid.UUID, model.PageQuery) ([]model.Event, int64, error) {
	return nil, 0, nil
}
func (r *singleEventRepo) ListPublished(context.Context, model.PageQuery) ([]model.Event, int64, error) {
	return nil, 0, nil
}
func (r *singleEventRepo) SearchPublished(context.Context, string, model.PageQuery) ([]model.Event, int64, error) {
	return nil, 0, nil
}
