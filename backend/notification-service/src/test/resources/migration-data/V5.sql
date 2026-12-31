INSERT INTO notifications (id, recipient_user_id, type, title, message, reference_type, reference_id, is_read, read_at, dedupe_key, created_at) VALUES
    (1, 2, 'TASK_ASSIGNED', 'New task', 'Ada assigned you “Größe 😀”.', 'TASK', 1, FALSE, NULL, NULL, '2026-01-02 03:04:05.123456'),
    (2, 2, 'TASK_UNASSIGNED', 'Task moved', 'No longer yours.', 'TASK', 1, TRUE, '2026-01-03 00:00:00', NULL, '2026-01-02 03:04:05'),
    (3, 1, 'TASK_STATUS_CHANGED', 'Status', 'Done.', 'TASK', 2, FALSE, NULL, NULL, '2026-01-02 03:04:05'),
    (4, 1, 'TASK_UPDATED', 'Task updated', 'Changed.', 'TASK', 2, FALSE, NULL, NULL, '2026-01-02 03:04:05'),
    (5, 1, 'TASK_COMMENTED', 'New comment', 'Hello.', 'TASK', 2, FALSE, NULL, NULL, '2026-01-02 03:04:05'),
    (6, 2, 'TASK_DUE_SOON', 'Due soon', 'Tomorrow.', 'TASK', 1, FALSE, NULL, 'due-soon:1:2:2026-01-05', '2026-01-04 03:04:05');
