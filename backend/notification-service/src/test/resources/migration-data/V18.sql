INSERT INTO audit_logs (id, event_id, action, occurred_at, actor_user_id, subject_type, subject_id, subject_name, project_id, affected_user_id, old_value, new_value, request_id) VALUES
    (1, '00000000-0000-0000-0000-000000000001', 'MEMBER_ROLE_CHANGED', '2026-12-31 10:00:00.123456', 1, 'PROJECT', 1, 'Garden 😀', 1, 2, 'MEMBER', 'MANAGER', 'request-1'),
    (2, '00000000-0000-0000-0000-000000000002', 'SIGN_IN_FAILED', '2026-12-31 10:00:00', NULL, 'USER', NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO email_log (id, notification_id, recipient_user_id, status, attempts, next_attempt_at, created_at, sent_at, last_error) VALUES
    (1, 1, 2, 'WAITING', 0, '2026-12-31 10:00:30', '2026-12-31 10:00:00.123456', NULL, NULL),
    (2, 9, 2, 'SENT', 1, '2026-12-31 10:10:30', '2026-12-31 10:00:00', '2026-12-31 10:00:31', NULL),
    (3, 10, 2, 'FAILED', 3, '2026-12-31 10:10:30', '2026-12-30 09:00:00', NULL, 'The mail server refused the email (550)');
INSERT INTO notification_mutes (user_id, type, created_at, in_app_off, email_off) VALUES (3, 'TASK_ASSIGNED', '2026-12-31 10:00:00', FALSE, TRUE);
