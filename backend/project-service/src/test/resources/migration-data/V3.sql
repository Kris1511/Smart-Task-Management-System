INSERT INTO projects (id, name, description, owner_user_id, status, start_date, end_date, version, created_at, updated_at, deleted_at) VALUES
    (1, 'Garden 😀', REPEAT('x', 2000), 1, 'ACTIVE', '2026-01-01', '2026-01-01', 7, '2026-01-02 03:04:05.123456', '2026-01-02 03:04:05.123456', NULL),
    (2, 'Old', NULL, 2, 'COMPLETED', NULL, NULL, 0, '2026-01-02 03:04:05', '2026-01-02 03:04:05', '2026-02-01 00:00:00');
INSERT INTO project_members (id, project_id, user_id, project_role, joined_at) VALUES
    (1, 1, 1, 'OWNER', '2026-01-02 03:04:05.123456'), (2, 1, 2, 'MANAGER', '2026-01-02 03:04:05'), (3, 2, 2, 'OWNER', '2026-01-02 03:04:05'),
    (4, 1, 3, 'MEMBER', '2026-01-02 03:04:05');
