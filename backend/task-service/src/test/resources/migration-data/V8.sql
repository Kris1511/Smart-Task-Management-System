INSERT INTO task_dependencies (id, predecessor_task_id, successor_task_id, created_by_user_id, created_at) VALUES
    (1, 2, 1, 1, '2026-01-02 03:04:05.123456'), (2, 2, 3, 1, '2026-01-02 03:04:05');
INSERT INTO task_locks (name) VALUES ('dependencies:1');
INSERT INTO task_history (id, task_id, actor_user_id, type, old_value, new_value, created_at) VALUES
    (8, 1, 1, 'ESTIMATE_CHANGED', NULL, '60', '2026-01-06 00:00:00'), (9, 1, 1, 'DEPENDENCY_ADDED', NULL, '2', '2026-01-06 00:00:00'),
    (10, 1, 1, 'DEPENDENCY_REMOVED', '2', NULL, '2026-01-06 00:00:00'), (11, 1, 1, 'DEPENDENCY_OVERRIDDEN', NULL, '2', '2026-01-06 00:00:00');
