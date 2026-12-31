package model

import (
	"encoding/json"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
)

type EventStatus string

const (
	StatusDraft     EventStatus = "DRAFT"
	StatusPublished EventStatus = "PUBLISHED"
	StatusCancelled EventStatus = "CANCELLED"
	StatusCompleted EventStatus = "COMPLETED"
)

func (s EventStatus) Valid() bool {
	switch s {
	case StatusDraft, StatusPublished, StatusCancelled, StatusCompleted:
		return true
	}
	return false
}

// 9s trims trailing zeros and omits the decimal point when the fraction is
// zero, matching java.time.LocalDateTime#toString serialization.
const localDateTimeLayout = "2006-01-02T15:04:05.999999999"

// LocalDateTime mirrors java.time.LocalDateTime: ISO-8601 wall-clock time
// without timezone, serialized as "2026-12-31T20:00:00".
type LocalDateTime struct{ time.Time }

func (t *LocalDateTime) UnmarshalJSON(b []byte) error {
	if string(b) == "null" {
		return nil
	}
	var s string
	if err := json.Unmarshal(b, &s); err != nil {
		return fmt.Errorf("expected date-time string in ISO-8601 format")
	}
	parsed, err := ParseLocalDateTime(s)
	if err != nil {
		return err
	}
	*t = parsed
	return nil
}

func (t LocalDateTime) MarshalJSON() ([]byte, error) {
	return json.Marshal(t.UTC().Format(localDateTimeLayout))
}

func (t LocalDateTime) String() string {
	return t.UTC().Format(localDateTimeLayout)
}

func ParseLocalDateTime(s string) (LocalDateTime, error) {
	s = strings.TrimSpace(s)
	layouts := []string{
		"2006-01-02T15:04:05.999999999",
		"2006-01-02T15:04:05",
		"2006-01-02T15:04",
		time.RFC3339Nano,
	}
	for _, layout := range layouts {
		if parsed, err := time.Parse(layout, s); err == nil {
			return LocalDateTime{Time: parsed.UTC()}, nil
		}
	}
	return LocalDateTime{}, fmt.Errorf("invalid date-time %q (expected e.g. 2026-12-31T20:00:00)", s)
}

// Event is both the persistence model and the JSON response (same fields as
// the Java EventDto: id, name, start, end, venue, salesStart, salesEnd,
// status, organizerId, createdAt, updatedAt).
type Event struct {
	ID          uuid.UUID      `json:"id"`
	Name        string         `json:"name"`
	Start       LocalDateTime  `json:"start"`
	End         *LocalDateTime `json:"end"`
	Venue       string         `json:"venue"`
	SalesStart  *LocalDateTime `json:"salesStart"`
	SalesEnd    *LocalDateTime `json:"salesEnd"`
	Status      EventStatus    `json:"status"`
	OrganizerID uuid.UUID      `json:"organizerId"`
	CreatedAt   LocalDateTime  `json:"createdAt"`
	UpdatedAt   LocalDateTime  `json:"updatedAt"`
}

type CreateEventRequest struct {
	Name       string         `json:"name"`
	Start      *LocalDateTime `json:"start"`
	End        *LocalDateTime `json:"end"`
	Venue      string         `json:"venue"`
	SalesStart *LocalDateTime `json:"salesStart"`
	SalesEnd   *LocalDateTime `json:"salesEnd"`
	Status     EventStatus    `json:"status"`
}

func (r CreateEventRequest) Validate() error {
	var problems []string
	if strings.TrimSpace(r.Name) == "" {
		problems = append(problems, "name must not be blank")
	}
	if r.Start == nil {
		problems = append(problems, "start is required")
	}
	if strings.TrimSpace(r.Venue) == "" {
		problems = append(problems, "venue must not be blank")
	}
	switch {
	case r.Status == "":
		problems = append(problems, "status is required")
	case !r.Status.Valid():
		problems = append(problems, "status must be one of DRAFT, PUBLISHED, CANCELLED, COMPLETED")
	}
	if len(problems) > 0 {
		return fmt.Errorf("%s", strings.Join(problems, "; "))
	}
	return nil
}

type UpdateEventRequest struct {
	ID         *uuid.UUID     `json:"id"`
	Name       string         `json:"name"`
	Start      *LocalDateTime `json:"start"`
	End        *LocalDateTime `json:"end"`
	Venue      string         `json:"venue"`
	SalesStart *LocalDateTime `json:"salesStart"`
	SalesEnd   *LocalDateTime `json:"salesEnd"`
	Status     EventStatus    `json:"status"`
}

func (r UpdateEventRequest) Validate() error {
	return CreateEventRequest{
		Name:       r.Name,
		Start:      r.Start,
		End:        r.End,
		Venue:      r.Venue,
		SalesStart: r.SalesStart,
		SalesEnd:   r.SalesEnd,
		Status:     r.Status,
	}.Validate()
}

type Sort struct {
	Field string
	Desc  bool
}

type PageQuery struct {
	Page int
	Size int
	Sort []Sort
}

// --- Spring Data Page<T> compatible JSON shape ---

type SortInfo struct {
	Empty    bool `json:"empty"`
	Sorted   bool `json:"sorted"`
	Unsorted bool `json:"unsorted"`
}

type PageableInfo struct {
	PageNumber int      `json:"pageNumber"`
	PageSize   int      `json:"pageSize"`
	Sort       SortInfo `json:"sort"`
	Offset     int64    `json:"offset"`
	Paged      bool     `json:"paged"`
	Unpaged    bool     `json:"unpaged"`
}

type Page[T any] struct {
	Content          []T          `json:"content"`
	Pageable         PageableInfo `json:"pageable"`
	Last             bool         `json:"last"`
	TotalElements    int64        `json:"totalElements"`
	TotalPages       int          `json:"totalPages"`
	Size             int          `json:"size"`
	Number           int          `json:"number"`
	Sort             SortInfo     `json:"sort"`
	NumberOfElements int          `json:"numberOfElements"`
	First            bool         `json:"first"`
	Empty            bool         `json:"empty"`
}

func NewPage[T any](content []T, page, size int, total int64, sorted bool) Page[T] {
	if content == nil {
		content = []T{}
	}
	sortInfo := SortInfo{Sorted: sorted, Empty: !sorted, Unsorted: !sorted}
	totalPages := 0
	if size > 0 && total > 0 {
		totalPages = int((total + int64(size) - 1) / int64(size))
	}
	return Page[T]{
		Content: content,
		Pageable: PageableInfo{
			PageNumber: page,
			PageSize:   size,
			Sort:       sortInfo,
			Offset:     int64(page) * int64(size),
			Paged:      true,
			Unpaged:    false,
		},
		Last:             totalPages == 0 || page >= totalPages-1,
		TotalElements:    total,
		TotalPages:       totalPages,
		Size:             size,
		Number:           page,
		Sort:             sortInfo,
		NumberOfElements: len(content),
		First:            page == 0,
		Empty:            len(content) == 0,
	}
}
