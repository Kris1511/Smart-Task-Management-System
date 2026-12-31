INSERT INTO recurring_tasks (id, project_id, title, description, assignee_user_id, priority, estimated_minutes, frequency, interval_count, start_date, end_date, time_zone, create_days_before, status, next_date, next_run_at, created_by_user_id, version, created_at, updated_at) VALUES
    (1, 1, 'Every month', NULL, 2, 'MEDIUM', 30, 'MONTHLY', 1, '2026-01-31', NULL, 'Asia/Kolkata', 3, 'ACTIVE', '2026-02-28', '2026-02-24 18:30:00', 1, 2, '2026-01-02 03:04:05.123456', '2026-01-02 03:04:05'),
    (2, 1, 'Over', 'It was', NULL, 'LOW', NULL, 'DAILY', 365, '2025-01-01', '2025-12-31', 'UTC', 0, 'ENDED', NULL, NULL, 1, 0, '2026-01-02 03:04:05', '2026-01-02 03:04:05');
INSERT INTO tasks (id, project_id, title, reporter_user_id, status, status_rank, priority, priority_rank, created_at, updated_at, recurring_task_id, occurrence_date) VALUES
    (4, 1, 'Every month', 1, 'TODO', 0, 'MEDIUM', 1, '2026-01-28 00:00:00', '2026-01-28 00:00:00', 1, '2026-01-31');
