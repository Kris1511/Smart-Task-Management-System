INSERT INTO refresh_tokens (id, user_id, token_hash, family_id, expires_at, created_at, revoked_at, revoked_reason) VALUES
    (6, 1, REPEAT('f', 64), '00000000-0000-0000-0000-000000000005', '2026-01-09 03:04:05', '2026-01-02 03:04:05', '2026-01-03 00:00:00', 'PASSWORD_CHANGED');
