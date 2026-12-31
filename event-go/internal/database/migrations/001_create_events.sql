-- Same schema as event-java/src/main/resources/db/migration/V1__create_events.sql
CREATE TABLE IF NOT EXISTS events (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    start_time TIMESTAMP NOT NULL,
    end_time TIMESTAMP,
    venue VARCHAR(255) NOT NULL,
    sales_start TIMESTAMP,
    sales_end TIMESTAMP,
    status VARCHAR(50) NOT NULL,
    organizer_id UUID NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_events_organizer_id ON events(organizer_id);

CREATE INDEX IF NOT EXISTS idx_events_status ON events(status);
