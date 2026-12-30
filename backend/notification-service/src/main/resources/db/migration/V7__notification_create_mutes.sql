-- Notification module: notification types a user has switched off. No row = the type is on.
CREATE TABLE notification_mutes (
    user_id    BIGINT      NOT NULL,
    type       VARCHAR(30) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_notification_mutes PRIMARY KEY (user_id, type),
    CONSTRAINT ck_notification_mutes_type CHECK (type IN ('TASK_STATUS_CHANGED', 'TASK_UPDATED', 'TASK_COMMENTED',
        'TASK_DUE_SOON'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
