package httpapi

import (
	"log/slog"
	"net/http"
	"strconv"
	"strings"

	"github.com/google/uuid"

	"github.com/example/eventticketplatform/event-go/internal/apperr"
	"github.com/example/eventticketplatform/event-go/internal/auth"
	"github.com/example/eventticketplatform/event-go/internal/model"
	"github.com/example/eventticketplatform/event-go/internal/service"
)

type API struct {
	svc      *service.EventService
	verifier *auth.Verifier
	log      *slog.Logger
}

func NewAPI(svc *service.EventService, verifier *auth.Verifier, log *slog.Logger) *API {
	return &API{svc: svc, verifier: verifier, log: log}
}

// Router wires the event service endpoints:
//
//	public:    GET /api/v1/published-events, GET /api/v1/published-events/{eventId}
//	auth:      POST/GET /api/v1/events, GET/PUT/DELETE /api/v1/events/{eventId}
//	internal:  GET /internal/events/{eventId}   (auth required, used by ticket-service)
//	ops:       GET /actuator/health, GET /actuator/info
func (a *API) Router() http.Handler {
	mux := http.NewServeMux()

	mux.HandleFunc("GET /actuator/health", a.health)
	mux.HandleFunc("GET /actuator/info", a.info)

	// Public (no JWT)
	mux.HandleFunc("GET /api/v1/published-events", a.listPublishedEvents)
	mux.HandleFunc("GET /api/v1/published-events/{eventId}", a.getPublishedEvent)

	// Organizer endpoints (JWT required; mutations require ORGANIZER role)
	mux.HandleFunc("POST /api/v1/events", a.requireRole("ORGANIZER")(a.createEvent))
	mux.HandleFunc("GET /api/v1/events", a.requireAuth(a.listMyEvents))
	mux.HandleFunc("GET /api/v1/events/{eventId}", a.requireAuth(a.getMyEvent))
	mux.HandleFunc("PUT /api/v1/events/{eventId}", a.requireRole("ORGANIZER")(a.updateEvent))
	mux.HandleFunc("DELETE /api/v1/events/{eventId}", a.requireRole("ORGANIZER")(a.deleteEvent))

	// Internal service-to-service endpoint (JWT required, not routed by the gateway)
	mux.HandleFunc("GET /internal/events/{eventId}", a.requireAuth(a.getInternalEvent))

	return a.withRequestLogging(mux)
}

func (a *API) requireRole(roles ...string) func(http.HandlerFunc) http.HandlerFunc {
	return func(next http.HandlerFunc) http.HandlerFunc {
		return a.requireAuth(func(w http.ResponseWriter, r *http.Request) {
			claims := auth.ClaimsFromContext(r.Context())
			if !claims.HasRole(roles...) {
				writeError(w, r, http.StatusForbidden, "Forbidden")
				return
			}
			next(w, r)
		})
	}
}

func (a *API) requireAuth(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		header := r.Header.Get("Authorization")
		const prefix = "Bearer "
		if len(header) <= len(prefix) || !strings.EqualFold(header[:len(prefix)], prefix) {
			writeError(w, r, http.StatusUnauthorized, "Missing bearer token")
			return
		}
		rawToken := strings.TrimSpace(header[len(prefix):])
		claims, err := a.verifier.Verify(r.Context(), rawToken)
		if err != nil {
			a.log.Warn("JWT verification failed", "path", r.URL.Path, "error", err)
			writeError(w, r, http.StatusUnauthorized, "Invalid or expired token")
			return
		}
		next(w, r.WithContext(auth.WithClaims(r.Context(), claims)))
	}
}

func (a *API) subject(r *http.Request) (uuid.UUID, *auth.Claims, error) {
	claims := auth.ClaimsFromContext(r.Context())
	if claims == nil {
		return uuid.Nil, nil, apperr.Unauthorized("Unauthenticated")
	}
	id, err := uuid.Parse(claims.Subject)
	if err != nil {
		// Same as Java: UUID.fromString(jwt.getSubject()) fails -> Bad Request via GlobalExceptionHandler
		return uuid.Nil, nil, apperr.BadRequest("Invalid user subject: %s", claims.Subject)
	}
	return id, claims, nil
}

func eventIDFromPath(r *http.Request) (uuid.UUID, error) {
	raw := r.PathValue("eventId")
	id, err := uuid.Parse(raw)
	if err != nil {
		return uuid.Nil, apperr.BadRequest("Invalid eventId: %s", raw)
	}
	return id, nil
}

// parsePageQuery parses Spring-style pageable params: page (0-based), size, sort=field,dir.
func parsePageQuery(r *http.Request) (model.PageQuery, error) {
	values := r.URL.Query()

	page := 0
	if raw := values.Get("page"); raw != "" {
		parsed, err := strconv.Atoi(raw)
		if err != nil || parsed < 0 {
			return model.PageQuery{}, apperr.BadRequest("Invalid page parameter: %s", raw)
		}
		page = parsed
	}

	size := 20
	if raw := values.Get("size"); raw != "" {
		parsed, err := strconv.Atoi(raw)
		if err != nil || parsed < 1 || parsed > 2000 {
			return model.PageQuery{}, apperr.BadRequest("Invalid size parameter: %s", raw)
		}
		size = parsed
	}

	var sorts []model.Sort
	for _, raw := range values["sort"] {
		parts := strings.Split(raw, ",")
		field := strings.TrimSpace(parts[0])
		if field == "" {
			continue
		}
		desc := false
		if len(parts) > 1 {
			switch strings.ToLower(strings.TrimSpace(parts[1])) {
			case "asc":
				desc = false
			case "desc":
				desc = true
			default:
				return model.PageQuery{}, apperr.BadRequest("Invalid sort direction: %s", parts[1])
			}
		}
		sorts = append(sorts, model.Sort{Field: field, Desc: desc})
	}

	return model.PageQuery{Page: page, Size: size, Sort: sorts}, nil
}

// --- Handlers ---

func (a *API) createEvent(w http.ResponseWriter, r *http.Request) {
	userID, claims, err := a.subject(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	var req model.CreateEventRequest
	if err := decodeJSON(w, r, &req); err != nil {
		a.handleError(w, r, a.badJSONError(r, err))
		return
	}
	if err := req.Validate(); err != nil {
		a.handleError(w, r, apperr.BadRequest("%s", err.Error()))
		return
	}
	event, err := a.svc.Create(r.Context(), userID, req, claims.RawToken)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	writeJSON(w, http.StatusCreated, event)
}

func (a *API) listMyEvents(w http.ResponseWriter, r *http.Request) {
	userID, _, err := a.subject(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	pageQuery, err := parsePageQuery(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	page, err := a.svc.ListForOrganizer(r.Context(), userID, pageQuery)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	writeJSON(w, http.StatusOK, page)
}

func (a *API) getMyEvent(w http.ResponseWriter, r *http.Request) {
	userID, _, err := a.subject(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	eventID, err := eventIDFromPath(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	event, err := a.svc.GetForOrganizer(r.Context(), userID, eventID)
	if err != nil {
		a.handleReadError(w, r, err)
		return
	}
	writeJSON(w, http.StatusOK, event)
}

func (a *API) updateEvent(w http.ResponseWriter, r *http.Request) {
	userID, _, err := a.subject(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	eventID, err := eventIDFromPath(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	var req model.UpdateEventRequest
	if err := decodeJSON(w, r, &req); err != nil {
		a.handleError(w, r, a.badJSONError(r, err))
		return
	}
	// Request validation runs first, then the
	// service checks id null/mismatch.
	if err := req.Validate(); err != nil {
		a.handleError(w, r, apperr.BadRequest("%s", err.Error()))
		return
	}
	if req.ID == nil {
		a.handleError(w, r, apperr.BadRequest("Event ID can't be null"))
		return
	}
	if *req.ID != eventID {
		a.handleError(w, r, apperr.BadRequest("Can't update the id of an event"))
		return
	}
	event, err := a.svc.UpdateForOrganizer(r.Context(), userID, eventID, req)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	writeJSON(w, http.StatusOK, event)
}

func (a *API) deleteEvent(w http.ResponseWriter, r *http.Request) {
	userID, _, err := a.subject(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	eventID, err := eventIDFromPath(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	if err := a.svc.DeleteForOrganizer(r.Context(), userID, eventID); err != nil {
		a.handleError(w, r, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

func (a *API) listPublishedEvents(w http.ResponseWriter, r *http.Request) {
	pageQuery, err := parsePageQuery(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	query := r.URL.Query().Get("q")
	if err := service.ValidateSearchQuery(query); err != nil {
		a.handleError(w, r, err)
		return
	}
	var page model.Page[model.Event]
	if strings.TrimSpace(query) == "" {
		page, err = a.svc.ListPublished(r.Context(), pageQuery)
	} else {
		page, err = a.svc.SearchPublished(r.Context(), query, pageQuery)
	}
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	writeJSON(w, http.StatusOK, page)
}

func (a *API) getPublishedEvent(w http.ResponseWriter, r *http.Request) {
	eventID, err := eventIDFromPath(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	event, err := a.svc.GetPublished(r.Context(), eventID)
	if err != nil {
		a.handleReadError(w, r, err)
		return
	}
	writeJSON(w, http.StatusOK, event)
}

func (a *API) getInternalEvent(w http.ResponseWriter, r *http.Request) {
	eventID, err := eventIDFromPath(r)
	if err != nil {
		a.handleError(w, r, err)
		return
	}
	event, err := a.svc.GetByID(r.Context(), eventID)
	if err != nil {
		a.handleReadError(w, r, err)
		return
	}
	writeJSON(w, http.StatusOK, event)
}
