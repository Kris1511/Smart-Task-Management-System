-- Task module (A1): estimates, and time spent on tasks. user_id is a logical reference to auth users.

ALTER TABLE tasks
    ADD COLUMN estimated_minutes INT NULL,
    ADD CONSTRAINT ck_tasks_estimate CHECK (estimated_minutes IS NULL OR estimated_minutes BETWEEN 1 AND 60000);

CREATE TABLE task_time_entries (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    task_id          BIGINT       NOT NULL,
    user_id          BIGINT       NOT NULL,
    started_at       DATETIME(6)  NOT NULL,
    -- NULL while the timer is running.
    ended_at         DATETIME(6)  NULL,
    -- Calculated by MySQL, so it always fits the two times.
    duration_seconds BIGINT GENERATED ALWAYS AS (TIMESTAMPDIFF(SECOND, started_at, ended_at)) STORED,
    -- The user while the timer is running, otherwise NULL. Its unique key allows one running timer per person.
    running_user_id  BIGINT GENERATED ALWAYS AS (IF(ended_at IS NULL, user_id, NULL)) STORED,
    -- Entered by hand, or corrected afterwards.
    manual           BOOLEAN      NOT NULL,
    note             VARCHAR(255) NULL,
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       DATETIME(6)  NOT NULL,
    updated_at       DATETIME(6)  NOT NULL,
    CONSTRAINT pk_task_time_entries PRIMARY KEY (id),
    CONSTRAINT uk_task_time_entries_running UNIQUE (running_user_id),
    CONSTRAINT fk_task_time_entries_task FOREIGN KEY (task_id) REFERENCES tasks (id) ON DELETE CASCADE,
    CONSTRAINT ck_task_time_entries_order CHECK (ended_at IS NULL OR ended_at >= started_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_task_time_entries_task ON task_time_entries (task_id, started_at);
CREATE INDEX ix_task_time_entries_user ON task_time_entries (user_id, started_at);
