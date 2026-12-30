-- Notification module: priority, mention, overdue and project membership get types of their own.
ALTER TABLE notifications DROP CHECK ck_notifications_type;
ALTER TABLE notifications ADD CONSTRAINT ck_notifications_type CHECK (type IN ('TASK_ASSIGNED', 'TASK_UNASSIGNED',
    'TASK_STATUS_CHANGED', 'TASK_PRIORITY_CHANGED', 'TASK_UPDATED', 'TASK_COMMENTED', 'TASK_MENTIONED', 'TASK_DUE_SOON',
    'TASK_OVERDUE', 'PROJECT_MEMBER_ADDED', 'PROJECT_MEMBER_REMOVED', 'PROJECT_ROLE_CHANGED'));

ALTER TABLE notification_mutes DROP CHECK ck_notification_mutes_type;
ALTER TABLE notification_mutes ADD CONSTRAINT ck_notification_mutes_type CHECK (type IN ('TASK_STATUS_CHANGED',
    'TASK_PRIORITY_CHANGED', 'TASK_UPDATED', 'TASK_COMMENTED', 'TASK_MENTIONED', 'TASK_DUE_SOON', 'TASK_OVERDUE'));

-- Until now a new priority was reported as "task updated". Whoever switched that off does not want this one either.
INSERT INTO notification_mutes (user_id, type, created_at)
SELECT user_id, 'TASK_PRIORITY_CHANGED', created_at FROM notification_mutes WHERE type = 'TASK_UPDATED';
