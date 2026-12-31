INSERT INTO outgoing_events (id, event_id, kind, payload, request_id, created_at, attempts, next_attempt_at, failed_at, last_error) VALUES
    (1, '00000000-0000-0000-0000-000000000001', 'MEMBERSHIP', '{"any":"thing 😀"}', 'request-1', '2026-12-31 10:00:00.000001', 0, '2026-12-31 10:00:00.000001', NULL, NULL),
    (2, '00000000-0000-0000-0000-000000000002', 'AUDIT', '{}', NULL, '2026-12-27 10:00:00', 400, '2026-12-30 10:00:00', '2026-12-30 10:00:00', 'Refused: 400 BAD_REQUEST');
