INSERT INTO tasks (id, project_id, title, description, assignee_user_id, reporter_user_id, status, status_rank, priority, priority_rank, due_at, completed_at, version, created_at, updated_at, deleted_at) VALUES
    (1, 1, 'Water the plants 😀', REPEAT('x', 5000), 2, 1, 'TODO', 0, 'LOW', 0, '2026-01-05 22:30:00.000001', NULL, 3, '2026-01-02 03:04:05.123456', '2026-01-02 03:04:05.123456', NULL),
    (2, 1, 'Buy seeds', NULL, NULL, 1, 'DONE', 4, 'URGENT', 3, NULL, '2026-01-04 00:00:00', 0, '2026-01-02 03:04:05', '2026-01-04 00:00:00', NULL),
    (3, 2, 'Deleted', NULL, 3, 1, 'BLOCKED', 3, 'HIGH', 2, NULL, NULL, 0, '2026-01-02 03:04:05', '2026-01-04 00:00:00', '2026-01-05 00:00:00');
INSERT INTO task_comments (id, task_id, author_user_id, body, created_at) VALUES
    (1, 1, 2, 'Größe?\nSecond line', '2026-01-02 03:04:05.123456'), (2, 2, 1, 'Done.', '2026-01-04 00:00:00');
INSERT INTO task_history (id, task_id, actor_user_id, type, old_value, new_value, created_at) VALUES
    (1, 1, 1, 'CREATED', NULL, NULL, '2026-01-02 03:04:05.123456'), (2, 1, 1, 'DETAILS_CHANGED', NULL, 'title', '2026-01-02 03:04:06'),
    (3, 2, 2, 'STATUS_CHANGED', 'TODO', 'DONE', '2026-01-04 00:00:00'), (4, 2, 2, 'PRIORITY_CHANGED', 'LOW', 'URGENT', '2026-01-04 00:00:00'),
    (5, 1, 1, 'ASSIGNEE_CHANGED', NULL, '2', '2026-01-04 00:00:00'), (6, 1, 1, 'DUE_DATE_CHANGED', NULL, '2026-01-05', '2026-01-04 00:00:00'),
    (7, 3, 1, 'DELETED', NULL, NULL, '2026-01-05 00:00:00');
