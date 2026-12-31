-- Notification module: the audit log of all services, and emails.

-- Who did what. Rows are only ever added; the application has no way to change or delete one.
-- All IDs are logical references to other modules (no cross-module foreign keys).
CREATE TABLE audit_logs (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    -- The ID the sending service gave the event: an event that arrives twice is recorded once.
    event_id         CHAR(36)     NOT NULL,
    action           VARCHAR(40)  NOT NULL,
    occurred_at      DATETIME(6)  NOT NULL,
    -- NULL = unknown (a failed sign-in) or the system itself.
    actor_user_id    BIGINT       NULL,
    subject_type     VARCHAR(20)  NOT NULL,
    subject_id       BIGINT       NULL,
    -- The name at that time.
    subject_name     VARCHAR(200) NULL,
    project_id       BIGINT       NULL,
    affected_user_id BIGINT       NULL,
    old_value        VARCHAR(500) NULL,
    new_value        VARCHAR(500) NULL,
    request_id       VARCHAR(64)  NULL,
    CONSTRAINT pk_audit_logs PRIMARY KEY (id),
    CONSTRAINT uk_audit_logs_event UNIQUE (event_id),
    CONSTRAINT ck_audit_logs_subject CHECK (subject_type IN ('USER', 'PROJECT', 'TASK'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- Newest first, alone and for each filter.
CREATE INDEX ix_audit_logs_occurred ON audit_logs (occurred_at);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_user_id, occurred_at);
CREATE INDEX ix_audit_logs_action ON audit_logs (action, occurred_at);
CREATE INDEX ix_audit_logs_subject ON audit_logs (subject_type, subject_id, occurred_at);

-- One row for each notification that is also sent by email: first the queue, then the record of what was sent.
-- The address and the text are not stored; they are looked up when the email is sent.
CREATE TABLE email_log (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    notification_id   BIGINT       NOT NULL,
    recipient_user_id BIGINT       NOT NULL,
    status            VARCHAR(10)  NOT NULL,
    attempts          INT          NOT NULL DEFAULT 0,
    next_attempt_at   DATETIME(6)  NOT NULL,
    created_at        DATETIME(6)  NOT NULL,
    sent_at           DATETIME(6)  NULL,
    last_error        VARCHAR(200) NULL,
    CONSTRAINT pk_email_log PRIMARY KEY (id),
    CONSTRAINT uk_email_log_notification UNIQUE (notification_id),
    CONSTRAINT fk_email_log_notification FOREIGN KEY (notification_id) REFERENCES notifications (id),
    -- SENDING: handed to the mail server, answer not known yet. Such an email is never sent again.
    CONSTRAINT ck_email_log_status CHECK (status IN ('WAITING', 'SENDING', 'SENT', 'SKIPPED', 'FAILED')),
    CONSTRAINT ck_email_log_sent CHECK ((status = 'SENT') = (sent_at IS NOT NULL))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_email_log_due ON email_log (status, next_attempt_at);
CREATE INDEX ix_email_log_status_created ON email_log (status, created_at);

-- What a user has switched off: the notification, only its email, or both. The rows so far switch off the notification.
ALTER TABLE notification_mutes
    ADD COLUMN in_app_off BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN email_off  BOOLEAN NOT NULL DEFAULT FALSE;

-- Notifications about assignments and membership are always delivered, but not everybody wants an email about them.
ALTER TABLE notification_mutes DROP CHECK ck_notification_mutes_type;
ALTER TABLE notification_mutes ADD CONSTRAINT ck_notification_mutes_type CHECK (
    (in_app_off OR email_off)
    AND (NOT in_app_off OR type IN ('TASK_STATUS_CHANGED', 'TASK_PRIORITY_CHANGED', 'TASK_UPDATED', 'TASK_COMMENTED',
        'TASK_MENTIONED', 'TASK_DUE_SOON', 'TASK_OVERDUE'))
    AND (NOT email_off OR type IN ('TASK_ASSIGNED', 'TASK_DUE_SOON', 'TASK_OVERDUE', 'PROJECT_MEMBER_ADDED')));
