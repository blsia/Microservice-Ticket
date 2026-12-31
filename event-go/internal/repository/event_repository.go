package repository

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/example/eventticketplatform/event-go/internal/apperr"
	"github.com/example/eventticketplatform/event-go/internal/model"
)

type EventRepository struct {
	pool *pgxpool.Pool
}

func NewEventRepository(pool *pgxpool.Pool) *EventRepository {
	return &EventRepository{pool: pool}
}

const eventColumns = `id, name, start_time, end_time, venue, sales_start, sales_end, status, organizer_id, created_at, updated_at`

// sortColumns whitelists sortable API property names (same as the JPA entity
// properties used by Spring Data's Pageable in event-java) and maps them to
// SQL columns. This also prevents SQL injection via the sort query param.
var sortColumns = map[string]string{
	"id":          "id",
	"name":        "name",
	"start":       "start_time",
	"end":         "end_time",
	"venue":       "venue",
	"salesStart":  "sales_start",
	"salesEnd":    "sales_end",
	"status":      "status",
	"organizerId": "organizer_id",
	"createdAt":   "created_at",
	"updatedAt":   "updated_at",
}

// NormalizeSort validates the requested sort fields/directions and returns a
// canonical copy (safe to put in cache keys and SQL).
func NormalizeSort(sorts []model.Sort) ([]model.Sort, error) {
	out := make([]model.Sort, 0, len(sorts))
	for _, s := range sorts {
		if _, ok := sortColumns[s.Field]; !ok {
			return nil, apperr.BadRequest("Invalid sort property: %s", s.Field)
		}
		out = append(out, s)
	}
	return out, nil
}

func orderClause(sorts []model.Sort) string {
	if len(sorts) == 0 {
		return ""
	}
	parts := make([]string, 0, len(sorts))
	for _, s := range sorts {
		dir := "ASC"
		if s.Desc {
			dir = "DESC"
		}
		parts = append(parts, fmt.Sprintf("%s %s", sortColumns[s.Field], dir))
	}
	return " ORDER BY " + strings.Join(parts, ", ")
}

func nullableTime(t *model.LocalDateTime) any {
	if t == nil {
		return nil
	}
	return t.Time
}

func scanEvent(row pgx.Row) (*model.Event, error) {
	var (
		e                    model.Event
		start                time.Time
		end                  *time.Time
		salesStart, salesEnd *time.Time
		status               string
		organizerID          uuid.UUID
		createdAt, updatedAt time.Time
	)
	err := row.Scan(
		&e.ID, &e.Name, &start, &end, &e.Venue, &salesStart, &salesEnd,
		&status, &organizerID, &createdAt, &updatedAt,
	)
	if err != nil {
		return nil, err
	}
	e.Start = model.LocalDateTime{Time: start}
	if end != nil {
		t := model.LocalDateTime{Time: *end}
		e.End = &t
	}
	if salesStart != nil {
		t := model.LocalDateTime{Time: *salesStart}
		e.SalesStart = &t
	}
	if salesEnd != nil {
		t := model.LocalDateTime{Time: *salesEnd}
		e.SalesEnd = &t
	}
	e.Status = model.EventStatus(status)
	e.OrganizerID = organizerID
	e.CreatedAt = model.LocalDateTime{Time: createdAt}
	e.UpdatedAt = model.LocalDateTime{Time: updatedAt}
	return &e, nil
}

func (r *EventRepository) Create(ctx context.Context, e *model.Event) (*model.Event, error) {
	row := r.pool.QueryRow(ctx,
		`INSERT INTO events (`+eventColumns+`) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11) RETURNING `+eventColumns,
		e.ID, e.Name, e.Start.Time, nullableTime(e.End), e.Venue,
		nullableTime(e.SalesStart), nullableTime(e.SalesEnd), string(e.Status),
		e.OrganizerID, e.CreatedAt.Time, e.UpdatedAt.Time,
	)
	return scanEvent(row)
}

func (r *EventRepository) Update(ctx context.Context, e *model.Event) (*model.Event, error) {
	row := r.pool.QueryRow(ctx,
		`UPDATE events SET name=$1, start_time=$2, end_time=$3, venue=$4, sales_start=$5, sales_end=$6,
		        status=$7, updated_at=$8
		 WHERE id=$9 AND organizer_id=$10
		 RETURNING `+eventColumns,
		e.Name, e.Start.Time, nullableTime(e.End), e.Venue,
		nullableTime(e.SalesStart), nullableTime(e.SalesEnd), string(e.Status),
		e.UpdatedAt.Time, e.ID, e.OrganizerID,
	)
	ev, err := scanEvent(row)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, nil
	}
	return ev, err
}

func (r *EventRepository) FindByIDAndOrganizer(ctx context.Context, id, organizerID uuid.UUID) (*model.Event, error) {
	row := r.pool.QueryRow(ctx,
		`SELECT `+eventColumns+` FROM events WHERE id=$1 AND organizer_id=$2`, id, organizerID)
	ev, err := scanEvent(row)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, nil
	}
	return ev, err
}

func (r *EventRepository) FindByID(ctx context.Context, id uuid.UUID) (*model.Event, error) {
	row := r.pool.QueryRow(ctx, `SELECT `+eventColumns+` FROM events WHERE id=$1`, id)
	ev, err := scanEvent(row)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, nil
	}
	return ev, err
}

func (r *EventRepository) FindPublishedByID(ctx context.Context, id uuid.UUID) (*model.Event, error) {
	row := r.pool.QueryRow(ctx,
		`SELECT `+eventColumns+` FROM events WHERE id=$1 AND status=$2`, id, string(model.StatusPublished))
	ev, err := scanEvent(row)
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, nil
	}
	return ev, err
}

func (r *EventRepository) DeleteByIDAndOrganizer(ctx context.Context, id, organizerID uuid.UUID) error {
	_, err := r.pool.Exec(ctx, `DELETE FROM events WHERE id=$1 AND organizer_id=$2`, id, organizerID)
	return err
}

// list runs the same WHERE clause twice (count + page) using a small helper.
func (r *EventRepository) list(ctx context.Context, where string, args []any, q model.PageQuery) ([]model.Event, int64, error) {
	var total int64
	if err := r.pool.QueryRow(ctx, `SELECT count(*) FROM events`+where, args...).Scan(&total); err != nil {
		return nil, 0, err
	}
	if total == 0 {
		return []model.Event{}, 0, nil
	}
	sql := `SELECT ` + eventColumns + ` FROM events` + where + orderClause(q.Sort) +
		fmt.Sprintf(" LIMIT $%d OFFSET $%d", len(args)+1, len(args)+2)
	listArgs := append(append([]any{}, args...), q.Size, q.Page*q.Size)

	rows, err := r.pool.Query(ctx, sql, listArgs...)
	if err != nil {
		return nil, 0, err
	}
	defer rows.Close()

	events := make([]model.Event, 0, q.Size)
	for rows.Next() {
		ev, err := scanEvent(rows)
		if err != nil {
			return nil, 0, err
		}
		events = append(events, *ev)
	}
	if err := rows.Err(); err != nil {
		return nil, 0, err
	}
	return events, total, nil
}

func (r *EventRepository) ListByOrganizer(ctx context.Context, organizerID uuid.UUID, q model.PageQuery) ([]model.Event, int64, error) {
	return r.list(ctx, ` WHERE organizer_id=$1`, []any{organizerID}, q)
}

func (r *EventRepository) ListPublished(ctx context.Context, q model.PageQuery) ([]model.Event, int64, error) {
	return r.list(ctx, ` WHERE status=$1`, []any{string(model.StatusPublished)}, q)
}

func (r *EventRepository) SearchPublished(ctx context.Context, query string, q model.PageQuery) ([]model.Event, int64, error) {
	return r.list(ctx, ` WHERE status=$1 AND name ILIKE '%' || $2 || '%'`,
		[]any{string(model.StatusPublished), query}, q)
}
