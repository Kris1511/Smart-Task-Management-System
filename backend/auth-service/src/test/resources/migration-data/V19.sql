INSERT INTO login_activity (id, user_id, occurred_at, result, session_id, ip_address, user_agent, ended_at, end_reason) VALUES
    (1, 1, '2026-12-31 10:00:00.123456', 'SIGNED_IN', '00000000-0000-0000-0000-000000000001', '2001:db8::1', 'Mozilla/5.0 😀', NULL, NULL),
    (2, 1, '2026-12-31 10:00:00', 'SIGNED_IN', '00000000-0000-0000-0000-000000000005', '203.0.113.7', NULL, '2026-12-31 11:00:00', 'PASSWORD_CHANGED'),
    (3, 2, '2026-12-31 10:00:00', 'WRONG_PASSWORD', NULL, NULL, NULL, NULL, NULL),
    (4, 1, '2026-12-31 12:00:00', 'CODE_NOT_ENTERED', NULL, '203.0.113.7', NULL, NULL, NULL);
INSERT INTO two_factor_codes (id, user_id, purpose, challenge_hash, code_hash, wrong_attempts, times_sent, sign_in_id, created_at, sent_at, expires_at) VALUES
    (1, 1, 'SIGN_IN', REPEAT('a', 64), REPEAT('b', 64), 2, 3, 4, '2026-12-31 12:00:00', '2026-12-31 12:03:00.5', '2026-12-31 12:13:00.5'),
    (2, 2, 'ENABLE', REPEAT('c', 64), REPEAT('d', 64), 0, 1, NULL, '2026-12-31 12:00:00', '2026-12-31 12:00:00', '2026-12-31 12:10:00');
INSERT INTO password_reset_tokens (id, user_id, token_hash, created_at, expires_at) VALUES
    (1, 1, REPEAT('a', 64), '2026-12-31 12:00:00.123456', '2026-12-31 12:30:00.123456');
INSERT INTO refresh_tokens (id, user_id, token_hash, family_id, expires_at, created_at, revoked_at, revoked_reason) VALUES
    (7, 1, REPEAT('0', 64), '00000000-0000-0000-0000-000000000006', '2026-01-09 03:04:05', '2026-01-02 03:04:05', '2026-01-03 00:00:00', 'ENDED_BY_USER');
UPDATE users SET two_factor_enabled = TRUE WHERE id = 1;
