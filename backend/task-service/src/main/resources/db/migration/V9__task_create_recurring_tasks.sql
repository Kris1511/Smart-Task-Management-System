-- Task module (A1): rules that create a task again and again. Dates are calendar dates in the rule's own time zone.

CREATE TABLE recurring_tasks (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    project_id         BIGINT        NOT NULL,
    title              VARCHAR(200)  NOT NULL,
    description        VARCHAR(5000) NULL,
    assignee_user_id   BIGINT        NULL,
    priority           VARCHAR(20)   NOT NULL,
    estimated_minutes  INT           NULL,
    -- Every interval_count days, weeks or months, counted from start_date.
    frequency          VARCHAR(10)   NOT NULL,
    interval_count     INT           NOT NULL,
    start_date         DATE          NOT NULL,
    end_date           DATE          NULL,
    time_zone          VARCHAR(64)   NOT NULL,
    -- The task is due on the date and is created this many days earlier.
    create_days_before INT           NOT NULL,
    status             VARCHAR(10)   NOT NULL,
    -- The next date without a task, and the moment (UTC) its task is to be created. Only while the rule is active.
    next_date          DATE          NULL,
    next_run_at        DATETIME(6)   NULL,
    created_by_user_id BIGINT        NOT NULL,
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         DATETIME(6)   NOT NULL,
    updated_at         DATETIME(6)   NOT NULL,
    CONSTRAINT pk_recurring_tasks PRIMARY KEY (id),
    CONSTRAINT ck_recurring_tasks_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT ck_recurring_tasks_estimate CHECK (estimated_minutes IS NULL OR estimated_minutes BETWEEN 1 AND 60000),
    CONSTRAINT ck_recurring_tasks_frequency CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY')),
    CONSTRAINT ck_recurring_tasks_interval CHECK (interval_count BETWEEN 1 AND 365),
    CONSTRAINT ck_recurring_tasks_dates CHECK (end_date IS NULL OR end_date >= start_date),
    CONSTRAINT ck_recurring_tasks_lead CHECK (create_days_before BETWEEN 0 AND 30),
    CONSTRAINT ck_recurring_tasks_status CHECK (status IN ('ACTIVE', 'PAUSED', 'ENDED')),
    CONSTRAINT ck_recurring_tasks_next CHECK ((status = 'ACTIVE') = (next_date IS NOT NULL)
        AND (status = 'ACTIVE') = (next_run_at IS NOT NULL))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_recurring_tasks_project ON recurring_tasks (project_id, status);
CREATE INDEX ix_recurring_tasks_next_run ON recurring_tasks (next_run_at);

-- The rule and the date a task was created for. The unique key makes a second task for the same date impossible, even if
-- two instances run the job at the same moment.
ALTER TABLE tasks
    ADD COLUMN recurring_task_id BIGINT NULL,
    ADD COLUMN occurrence_date   DATE   NULL,
    ADD CONSTRAINT uk_tasks_occurrence UNIQUE (recurring_task_id, occurrence_date),
    ADD CONSTRAINT fk_tasks_recurring_task FOREIGN KEY (recurring_task_id) REFERENCES recurring_tasks (id),
    ADD CONSTRAINT ck_tasks_occurrence CHECK ((recurring_task_id IS NULL) = (occurrence_date IS NULL));
