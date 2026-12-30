-- Task module: comments can be changed and deleted. Every earlier text is kept, and so is who a comment addresses.
ALTER TABLE task_comments
    ADD COLUMN edited_at          DATETIME(6) NULL,
    -- A deleted comment has an empty body; its last text is in task_comment_versions.
    ADD COLUMN deleted_at         DATETIME(6) NULL,
    ADD COLUMN deleted_by_user_id BIGINT      NULL,
    ADD CONSTRAINT ck_task_comments_deleted CHECK ((deleted_at IS NULL) = (deleted_by_user_id IS NULL));

CREATE TABLE task_comment_versions (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    comment_id  BIGINT        NOT NULL,
    body        VARCHAR(2000) NOT NULL,
    written_at  DATETIME(6)   NOT NULL,
    replaced_at DATETIME(6)   NOT NULL,
    CONSTRAINT pk_task_comment_versions PRIMARY KEY (id),
    CONSTRAINT fk_task_comment_versions_comment FOREIGN KEY (comment_id) REFERENCES task_comments (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_task_comment_versions_comment ON task_comment_versions (comment_id, id);

CREATE TABLE task_comment_mentions (
    comment_id BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    -- As written in the comment. People can change their name later; the comment keeps the old one.
    name       VARCHAR(255) NOT NULL,
    CONSTRAINT pk_task_comment_mentions PRIMARY KEY (comment_id, user_id),
    CONSTRAINT fk_task_comment_mentions_comment FOREIGN KEY (comment_id) REFERENCES task_comments (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE task_history DROP CHECK ck_task_history_type;
ALTER TABLE task_history ADD CONSTRAINT ck_task_history_type CHECK (type IN ('CREATED', 'DETAILS_CHANGED', 'STATUS_CHANGED',
    'PRIORITY_CHANGED', 'ASSIGNEE_CHANGED', 'DUE_DATE_CHANGED', 'DELETED', 'ESTIMATE_CHANGED', 'DEPENDENCY_ADDED',
    'DEPENDENCY_REMOVED', 'DEPENDENCY_OVERRIDDEN', 'COMMENT_DELETED'));
