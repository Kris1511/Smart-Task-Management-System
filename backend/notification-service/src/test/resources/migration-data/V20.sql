INSERT INTO email_log (id, notification_id, kind, recipient_user_id, status, attempts, next_attempt_at, created_at, sent_at, last_error) VALUES
    (4, NULL, 'SIGN_IN_CODE', 2, 'SENT', 1, '2026-12-31 10:00:00', '2026-12-31 10:00:00', '2026-12-31 10:00:01.5', NULL),
    (5, NULL, 'PASSWORD_RESET', 2, 'FAILED', 4, '2026-12-31 10:00:00', '2026-12-31 10:00:00', NULL, 'The mail server could not be reached');
