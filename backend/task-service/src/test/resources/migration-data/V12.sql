UPDATE task_comments SET edited_at = '2026-01-06 00:00:00' WHERE id = 1;
UPDATE task_comments SET deleted_at = '2026-01-06 00:00:00', deleted_by_user_id = 1 WHERE id = 2;
INSERT INTO task_comment_versions (id, comment_id, body, written_at, replaced_at) VALUES
    (1, 1, 'First text 😀', '2026-01-02 03:04:05.123456', '2026-01-06 00:00:00');
INSERT INTO task_comment_mentions (comment_id, user_id, name) VALUES (1, 1, 'Ada Admin');
INSERT INTO task_history (id, task_id, actor_user_id, type, old_value, new_value, created_at) VALUES
    (12, 2, 1, 'COMMENT_DELETED', '1', NULL, '2026-01-06 00:00:00');
