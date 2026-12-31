INSERT INTO notifications (id, recipient_user_id, type, title, message, reference_type, reference_id, is_read, read_at, dedupe_key, created_at) VALUES
    (7, 2, 'TASK_PRIORITY_CHANGED', 'Priority', 'Urgent.', 'TASK', 1, FALSE, NULL, NULL, '2026-01-06 00:00:00'),
    (8, 2, 'TASK_MENTIONED', 'You were mentioned', '@Bob', 'TASK', 1, FALSE, NULL, NULL, '2026-01-06 00:00:00'),
    (9, 2, 'TASK_OVERDUE', 'Overdue', 'Late.', 'TASK', 1, FALSE, NULL, 'overdue:1:2:2026-01-05', '2026-01-06 00:00:00'),
    (10, 2, 'PROJECT_MEMBER_ADDED', 'Welcome', 'Garden.', 'PROJECT', 1, FALSE, NULL, NULL, '2026-01-06 00:00:00'),
    (11, 2, 'PROJECT_ROLE_CHANGED', 'Role', 'Manager.', 'PROJECT', 1, FALSE, NULL, NULL, '2026-01-06 00:00:00'),
    (12, 2, 'PROJECT_MEMBER_REMOVED', 'Bye', 'Garden.', 'PROJECT', NULL, FALSE, NULL, NULL, '2026-01-06 00:00:00');
INSERT INTO notification_mutes (user_id, type, created_at) VALUES (2, 'TASK_MENTIONED', '2026-01-06 00:00:00'), (2, 'TASK_OVERDUE', '2026-01-06 00:00:00');
