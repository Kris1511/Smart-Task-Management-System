-- Task module: tasks, their comments and their change history.
-- project_id, assignee_user_id, reporter_user_id, author_user_id and actor_user_id are logical references
-- to other modules (no cross-module foreign keys). Deleted tasks keep their rows; deleted_at marks them.

CREATE TABLE tasks (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    project_id       BIGINT        NOT NULL,
    title            VARCHAR(200)  NOT NULL,
    description      VARCHAR(5000) NULL,
    assignee_user_id BIGINT        NULL,
    reporter_user_id BIGINT        NOT NULL,
    status           VARCHAR(20)   NOT NULL,
    -- Sort keys in workflow / severity order, kept in step with status and priority by the entity.
    status_rank      INT           NOT NULL,
    priority         VARCHAR(20)   NOT NULL,
    priority_rank    INT           NOT NULL,
    due_at           DATETIME(6)   NULL,
    completed_at     DATETIME(6)   NULL,
    version          BIGINT        NOT NULL DEFAULT 0,
    created_at       DATETIME(6)   NOT NULL,
    updated_at       DATETIME(6)   NOT NULL,
    deleted_at       DATETIME(6)   NULL,
    CONSTRAINT pk_tasks PRIMARY KEY (id),
    CONSTRAINT ck_tasks_status CHECK (status IN ('TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE', 'BLOCKED')),
    CONSTRAINT ck_tasks_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT ck_tasks_completed CHECK ((status = 'DONE') = (completed_at IS NOT NULL))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- Task lists are always scoped to projects; "my tasks" to an assignee; calendar and overdue to due_at.
CREATE INDEX ix_tasks_project_status ON tasks (project_id, deleted_at, status);
CREATE INDEX ix_tasks_assignee_status ON tasks (assignee_user_id, deleted_at, status);
CREATE INDEX ix_tasks_due ON tasks (due_at);

CREATE TABLE task_comments (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    task_id        BIGINT        NOT NULL,
    author_user_id BIGINT        NOT NULL,
    body           VARCHAR(2000) NOT NULL,
    created_at     DATETIME(6)   NOT NULL,
    CONSTRAINT pk_task_comments PRIMARY KEY (id),
    CONSTRAINT fk_task_comments_task FOREIGN KEY (task_id) REFERENCES tasks (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_task_comments_task ON task_comments (task_id, created_at);

-- One row per change: who changed which field of which task, from what to what.
CREATE TABLE task_history (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    task_id       BIGINT       NOT NULL,
    actor_user_id BIGINT       NOT NULL,
    type          VARCHAR(30)  NOT NULL,
    old_value     VARCHAR(255) NULL,
    new_value     VARCHAR(255) NULL,
    created_at    DATETIME(6)  NOT NULL,
    CONSTRAINT pk_task_history PRIMARY KEY (id),
    CONSTRAINT fk_task_history_task FOREIGN KEY (task_id) REFERENCES tasks (id) ON DELETE CASCADE,
    CONSTRAINT ck_task_history_type CHECK (type IN ('CREATED', 'DETAILS_CHANGED', 'STATUS_CHANGED',
        'PRIORITY_CHANGED', 'ASSIGNEE_CHANGED', 'DUE_DATE_CHANGED', 'DELETED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_task_history_task ON task_history (task_id, created_at);
-- Team activity (Phase 6) counts events per time bucket.
CREATE INDEX ix_task_history_created ON task_history (created_at);
