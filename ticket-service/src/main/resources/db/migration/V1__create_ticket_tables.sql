CREATE TABLE IF NOT EXISTS ticket_types (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    price NUMERIC(19,2) NOT NULL,
    description TEXT,
    total_available INTEGER,
    event_id UUID NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ticket_types_event_id ON ticket_types(event_id);

CREATE TABLE IF NOT EXISTS ticket (
    id UUID PRIMARY KEY,
    status VARCHAR(50) NOT NULL,
    ticket_type_id UUID REFERENCES ticket_types(id),
    purchaser_id UUID,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ticket_purchaser_id ON ticket(purchaser_id);

CREATE TABLE IF NOT EXISTS qr_codes (
    id UUID PRIMARY KEY,
    status VARCHAR(50) NOT NULL,
    value TEXT NOT NULL,
    ticket_id UUID REFERENCES ticket(id),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS ticket_validations (
    id UUID PRIMARY KEY,
    status VARCHAR(50) NOT NULL,
    method VARCHAR(50) NOT NULL,
    ticket_id UUID REFERENCES ticket(id),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);
