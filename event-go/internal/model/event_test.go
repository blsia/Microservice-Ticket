package model

import (
	"encoding/json"
	"strings"
	"testing"
	"time"

	"github.com/google/uuid"
)

func TestLocalDateTimeJSON(t *testing.T) {
	var ldt LocalDateTime
	if err := json.Unmarshal([]byte(`"2026-12-31T20:00:00"`), &ldt); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	out, err := json.Marshal(ldt)
	if err != nil {
		t.Fatalf("marshal: %v", err)
	}
	if string(out) != `"2026-12-31T20:00:00"` {
		t.Fatalf("got %s, want 2026-12-31T20:00:00", out)
	}

	// RFC3339 input is normalized to UTC wall-clock like the Java LocalDateTime contract.
	if err := json.Unmarshal([]byte(`"2026-12-31T22:00:00+02:00"`), &ldt); err != nil {
		t.Fatalf("unmarshal offset: %v", err)
	}
	if got := ldt.String(); got != "2026-12-31T20:00:00" {
		t.Fatalf("got %s, want 2026-12-31T20:00:00", got)
	}

	// Fractional seconds are trimmed like java.time.LocalDateTime#toString.
	frac := LocalDateTime{Time: time.Date(2026, 12, 31, 20, 0, 0, 123456000, time.UTC)}
	if out, _ := json.Marshal(frac); string(out) != `"2026-12-31T20:00:00.123456"` {
		t.Fatalf("fractional marshal got %s", out)
	}

	if err := json.Unmarshal([]byte(`"not-a-date"`), &ldt); err == nil {
		t.Fatal("expected error for invalid date")
	}
	if err := json.Unmarshal([]byte(`123`), &ldt); err == nil {
		t.Fatal("expected error for non-string date")
	}
}

func TestCreateEventRequestValidate(t *testing.T) {
	now := LocalDateTime{Time: time.Now().UTC()}
	valid := CreateEventRequest{
		Name:   "Concert",
		Start:  &now,
		Venue:  "Hall",
		Status: StatusPublished,
	}
	if err := valid.Validate(); err != nil {
		t.Fatalf("valid request rejected: %v", err)
	}

	cases := []struct {
		name string
		mod  func(*CreateEventRequest)
		want string
	}{
		{"blank name", func(r *CreateEventRequest) { r.Name = "  " }, "name"},
		{"nil start", func(r *CreateEventRequest) { r.Start = nil }, "start"},
		{"blank venue", func(r *CreateEventRequest) { r.Venue = "" }, "venue"},
		{"missing status", func(r *CreateEventRequest) { r.Status = "" }, "status"},
		{"unknown status", func(r *CreateEventRequest) { r.Status = "LIVE" }, "status must be one of"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			req := valid
			tc.mod(&req)
			err := req.Validate()
			if err == nil {
				t.Fatal("expected validation error")
			}
			if !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("error %q does not contain %q", err, tc.want)
			}
		})
	}
}

func TestUpdateEventRequestValidate(t *testing.T) {
	now := LocalDateTime{Time: time.Now().UTC()}
	id := uuid.New()
	req := UpdateEventRequest{
		ID:     &id,
		Name:   "Concert",
		Start:  &now,
		Venue:  "Hall",
		Status: StatusDraft,
	}
	if err := req.Validate(); err != nil {
		t.Fatalf("valid update rejected: %v", err)
	}
	req.Name = ""
	if err := req.Validate(); err == nil {
		t.Fatal("expected validation error for blank name")
	}
}

func TestPageShapeMatchesSpringData(t *testing.T) {
	now := LocalDateTime{Time: time.Now().UTC()}
	page := NewPage([]Event{{ID: uuid.New(), Name: "A", Start: now, Status: StatusPublished}}, 0, 20, 41, false)

	if page.TotalElements != 41 || page.TotalPages != 3 || page.Number != 0 || page.Size != 20 {
		t.Fatalf("unexpected paging metadata: %+v", page)
	}
	if !page.First || page.Last || page.Empty || page.NumberOfElements != 1 {
		t.Fatalf("unexpected flags: %+v", page)
	}
	if page.Content == nil {
		t.Fatal("content must be non-nil so JSON is [] not null")
	}
	raw, err := json.Marshal(page)
	if err != nil {
		t.Fatalf("marshal: %v", err)
	}
	for _, field := range []string{`"content"`, `"totalElements"`, `"totalPages"`, `"number"`, `"size"`, `"first"`, `"last"`, `"numberOfElements"`, `"empty"`, `"pageable"`, `"sort"`} {
		if !strings.Contains(string(raw), field) {
			t.Fatalf("page JSON missing %s: %s", field, raw)
		}
	}

	empty := NewPage([]Event(nil), 0, 20, 0, false)
	if !empty.Empty || !empty.Last || empty.TotalPages != 0 || empty.Content == nil {
		t.Fatalf("unexpected empty page: %+v", empty)
	}
}
