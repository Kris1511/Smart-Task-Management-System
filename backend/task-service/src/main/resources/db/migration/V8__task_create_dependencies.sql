-- Task module (A1): "task B waits for task A" (finish-to-start), within one project.
-- That both tasks belong to the same project and that there is no circle is checked by TaskDependencyService while it
-- holds the project's lock.

CREATE TABLE task_dependencies (
    id                  BIGINT      NOT NULL AUTO_INCREMENT,
    predecessor_task_id BIGINT      NOT NULL,
    successor_task_id   BIGINT      NOT NULL,
    created_by_user_id  BIGINT      NOT NULL,
    created_at          DATETIME(6) NOT NULL,
    CONSTRAINT pk_task_dependencies PRIMARY KEY (id),
    CONSTRAINT uk_task_dependencies_pair UNIQUE (successor_task_id, predecessor_task_id),
    CONSTRAINT fk_task_dependencies_predecessor FOREIGN KEY (predecessor_task_id) REFERENCES tasks (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_dependencies_successor FOREIGN KEY (successor_task_id) REFERENCES tasks (id) ON DELETE CASCADE,
    CONSTRAINT ck_task_dependencies_self CHECK (predecessor_task_id <> successor_task_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- One row per thing only one transaction at a time may work on, such as the dependencies of a project (TaskLocks).
-- The rows carry no information and may be deleted at any time.
CREATE TABLE task_locks (
    name VARCHAR(60) NOT NULL,
    CONSTRAINT pk_task_locks PRIMARY KEY (name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE task_history DROP CHECK ck_task_history_type;
ALTER TABLE task_history ADD CONSTRAINT ck_task_history_type CHECK (type IN ('CREATED', 'DETAILS_CHANGED', 'STATUS_CHANGED',
    'PRIORITY_CHANGED', 'ASSIGNEE_CHANGED', 'DUE_DATE_CHANGED', 'DELETED', 'ESTIMATE_CHANGED', 'DEPENDENCY_ADDED',
    'DEPENDENCY_REMOVED', 'DEPENDENCY_OVERRIDDEN'));
