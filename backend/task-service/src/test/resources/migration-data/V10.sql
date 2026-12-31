UPDATE tasks SET estimated_minutes = 60000 WHERE id = 1;
INSERT INTO task_time_entries (id, task_id, user_id, started_at, ended_at, manual, note, version, created_at, updated_at) VALUES
    (1, 1, 2, '2026-01-02 08:00:00', '2026-01-02 09:30:15.5', FALSE, NULL, 1, '2026-01-02 08:00:00', '2026-01-02 09:30:15.5'),
    (2, 1, 2, '2026-01-03 08:00:00', NULL, FALSE, NULL, 0, '2026-01-03 08:00:00', '2026-01-03 08:00:00'),
    (3, 2, 1, '2026-01-02 08:00:00', '2026-01-02 08:00:00', TRUE, 'Größe', 0, '2026-01-05 08:00:00', '2026-01-05 08:00:00');
