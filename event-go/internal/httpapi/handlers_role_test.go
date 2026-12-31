package httpapi

import (
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/example/eventticketplatform/event-go/internal/auth"
)

func TestRequireRole_Organizer(t *testing.T) {
	roleMiddleware := func(roles ...string) func(http.HandlerFunc) http.HandlerFunc {
		return func(next http.HandlerFunc) http.HandlerFunc {
			return func(w http.ResponseWriter, r *http.Request) {
				claims := auth.ClaimsFromContext(r.Context())
				if !claims.HasRole(roles...) {
					writeError(w, r, http.StatusForbidden, "Forbidden")
					return
				}
				next(w, r)
			}
		}
	}

	handler := roleMiddleware("ORGANIZER")(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusCreated)
	})

	run := func(roles []string) int {
		req := httptest.NewRequest(http.MethodPost, "/api/v1/events", nil)
		req = req.WithContext(auth.WithClaims(req.Context(), &auth.Claims{
			Subject: "user-123",
			Roles:   roles,
		}))
		rec := httptest.NewRecorder()
		handler(rec, req)
		return rec.Code
	}

	if code := run([]string{"USER"}); code != http.StatusForbidden {
		t.Fatalf("expected 403 for non-organizer, got %d", code)
	}
	if code := run([]string{"ORGANIZER"}); code != http.StatusCreated {
		t.Fatalf("expected 201 for organizer, got %d", code)
	}
}
