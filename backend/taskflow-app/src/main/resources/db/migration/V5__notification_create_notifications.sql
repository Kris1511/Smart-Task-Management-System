-- Notification module: in-app notifications.
-- recipient_user_id and reference_id are logical references to other modules (no cross-module foreign keys).

CREATE TABLE notifications (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    recipient_user_id BIGINT       NOT NULL,
    type              VARCHAR(30)  NOT NULL,
    title             VARCHAR(120) NOT NULL,
    message           VARCHAR(500) NOT NULL,
    reference_type    VARCHAR(20)  NULL,
    reference_id      BIGINT       NULL,
    is_read           BOOLEAN      NOT NULL DEFAULT FALSE,
    read_at           DATETIME(6)  NULL,
    -- Set for notifications that must be sent at most once (e.g. one "due soon" per task and due time).
    dedupe_key        VARCHAR(100) NULL,
    created_at        DATETIME(6)  NOT NULL,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT uk_notifications_dedupe UNIQUE (dedupe_key),
    CONSTRAINT ck_notifications_type CHECK (type IN ('TASK_ASSIGNED', 'TASK_UNASSIGNED', 'TASK_STATUS_CHANGED',
        'TASK_UPDATED', 'TASK_COMMENTED', 'TASK_DUE_SOON')),
    CONSTRAINT ck_notifications_read CHECK (is_read = (read_at IS NOT NULL))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- "My notifications, newest first" and "how many are unread".
CREATE INDEX ix_notifications_recipient ON notifications (recipient_user_id, is_read, created_at);
