package httpapi

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"time"

	"github.com/example/eventticketplatform/event-go/internal/apperr"
)

// ErrorResponse mirrors common-lib's ApiErrorResponse (same JSON fields as
// the Spring GlobalExceptionHandler output).
type ErrorResponse struct {
	Timestamp string `json:"timestamp"`
	Status    int    `json:"status"`
	Error     string `json:"error"`
	Message   string `json:"message"`
	Path      string `json:"path"`
}

func writeJSON(w http.ResponseWriter, status int, body any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	if body != nil {
		_ = json.NewEncoder(w).Encode(body)
	}
}

func writeError(w http.ResponseWriter, r *http.Request, status int, message string) {
	writeJSON(w, status, ErrorResponse{
		Timestamp: time.Now().UTC().Format(time.RFC3339Nano),
		Status:    status,
		Error:     http.StatusText(status),
		Message:   message,
		Path:      r.URL.Path,
	})
}

const internalErrorMessage = "Internal server error"

// handleError maps domain errors (*apperr.Error) to their HTTP status. Any
// 5xx is logged in full on the server and answered with a fixed generic body
// so driver errors, constraint names, connection strings or wrapped details
// never reach the client.
func (a *API) handleError(w http.ResponseWriter, r *http.Request, err error) {
	var appErr *apperr.Error
	if errors.As(err, &appErr) {
		if appErr.Status >= http.StatusInternalServerError {
			a.log.Error("internal error", "method", r.Method, "path", r.URL.Path, "status", appErr.Status, "error", err)
			writeError(w, r, appErr.Status, internalErrorMessage)
			return
		}
		writeError(w, r, appErr.Status, appErr.Message)
		return
	}
	a.log.Error("unhandled error", "method", r.Method, "path", r.URL.Path, "error", err)
	writeError(w, r, http.StatusInternalServerError, internalErrorMessage)
}

// handleReadError handles single-resource GET failures, which do
// `.orElse(ResponseEntity.notFound().build())`: 404 with an empty body.
func (a *API) handleReadError(w http.ResponseWriter, r *http.Request, err error) {
	var appErr *apperr.Error
	if errors.As(err, &appErr) && appErr.Status == http.StatusNotFound {
		w.WriteHeader(http.StatusNotFound)
		return
	}
	a.handleError(w, r, err)
}

// decodeJSON decodes the request body. The returned error is for server-side
// logging only; handlers must answer with badJSONError(), never with err.Error().
func decodeJSON(w http.ResponseWriter, r *http.Request, dst any) error {
	r.Body = http.MaxBytesReader(w, r.Body, 1<<20)
	dec := json.NewDecoder(r.Body)
	if err := dec.Decode(dst); err != nil {
		var maxErr *http.MaxBytesError
		if errors.As(err, &maxErr) {
			return fmt.Errorf("request body too large")
		}
		return fmt.Errorf("malformed JSON request: %w", err)
	}
	// Reject trailing data after the first JSON value.
	if err := dec.Decode(&struct{}{}); err != io.EOF {
		return fmt.Errorf("malformed JSON request: unexpected trailing data")
	}
	return nil
}

// badJSONError logs the decoder detail and returns the fixed client-facing
// validation error. Go's decoder messages include struct/field type names
// (e.g. "Go struct field CreateEventRequest.start of type model.LocalDateTime")
// which must not be exposed.
func (a *API) badJSONError(r *http.Request, err error) error {
	a.log.Warn("rejected request body", "method", r.Method, "path", r.URL.Path, "error", err)
	return apperr.BadRequest("Malformed JSON request")
}

type statusRecorder struct {
	http.ResponseWriter
	status int
}

func (s *statusRecorder) WriteHeader(code int) {
	s.status = code
	s.ResponseWriter.WriteHeader(code)
}

func (s *statusRecorder) Write(b []byte) (int, error) {
	if s.status == 0 {
		s.status = http.StatusOK
	}
	return s.ResponseWriter.Write(b)
}

// withRequestLogging is a tiny structured-logging middleware (compare with
// HTTP instrumentation expects).
func (a *API) withRequestLogging(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		rec := &statusRecorder{ResponseWriter: w, status: http.StatusOK}
		next.ServeHTTP(rec, r)
		a.log.Info("http request",
			"method", r.Method,
			"path", r.URL.Path,
			"status", rec.status,
			"duration_ms", time.Since(start).Milliseconds(),
		)
	})
}

func (a *API) info(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"app": map[string]any{
			"name":     "event-go",
			"language": "go",
			"version":  "0.1.0",
		},
	})
}

func (a *API) health(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{"status": "UP"})
}

var _ = slog.LevelInfo // keep slog import if logging changes
