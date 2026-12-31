INSERT INTO task_attachments (id, task_id, file_name, file_type, size_bytes, storage_key, uploaded_by_user_id, uploaded_at, deleted_at, deleted_by_user_id) VALUES
    (1, 1, 'Plan für später.pdf', 'PDF', 1, 'key-1', 1, '2026-01-02 03:04:05.123456', NULL, NULL),
    (2, 1, 'gone.png', 'PNG', 10485760, 'key-2', 2, '2026-01-02 03:04:05', '2026-01-03 00:00:00', 1);
INSERT INTO task_history (id, task_id, actor_user_id, type, old_value, new_value, created_at) VALUES
    (13, 1, 1, 'ATTACHMENT_ADDED', NULL, 'gone.png', '2026-01-02 03:04:05'), (14, 1, 1, 'ATTACHMENT_DELETED', 'gone.png', NULL, '2026-01-03 00:00:00');
