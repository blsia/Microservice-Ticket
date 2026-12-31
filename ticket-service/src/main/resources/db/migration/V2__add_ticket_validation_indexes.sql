CREATE UNIQUE INDEX IF NOT EXISTS ux_ticket_validations_ticket_id_valid
    ON ticket_validations(ticket_id) WHERE status = 'VALID';

CREATE INDEX IF NOT EXISTS idx_qr_codes_ticket_id_status
    ON qr_codes(ticket_id, status);
