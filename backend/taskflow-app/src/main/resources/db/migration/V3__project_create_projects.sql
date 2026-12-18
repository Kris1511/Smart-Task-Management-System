-- Project module: projects and their members.
-- owner_user_id and user_id are logical references to auth users (no cross-module foreign keys).
-- Archived projects keep their rows; deleted_at marks the archive time (soft delete).

CREATE TABLE projects (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    name          VARCHAR(120)  NOT NULL,
    description   VARCHAR(2000) NULL,
    owner_user_id BIGINT        NOT NULL,
    status        VARCHAR(20)   NOT NULL,
    start_date    DATE          NULL,
    end_date      DATE          NULL,
    version       BIGINT        NOT NULL DEFAULT 0,
    created_at    DATETIME(6)   NOT NULL,
    updated_at    DATETIME(6)   NOT NULL,
    deleted_at    DATETIME(6)   NULL,
    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT ck_projects_status CHECK (status IN ('PLANNING', 'ACTIVE', 'ON_HOLD', 'COMPLETED')),
    CONSTRAINT ck_projects_dates CHECK (start_date IS NULL OR end_date IS NULL OR end_date >= start_date)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_projects_owner ON projects (owner_user_id);
CREATE INDEX ix_projects_deleted_status ON projects (deleted_at, status);

CREATE TABLE project_members (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    project_id   BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL,
    project_role VARCHAR(20) NOT NULL,
    joined_at    DATETIME(6) NOT NULL,
    CONSTRAINT pk_project_members PRIMARY KEY (id),
    CONSTRAINT fk_project_members_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT uk_project_members_project_user UNIQUE (project_id, user_id),
    CONSTRAINT ck_project_members_role CHECK (project_role IN ('OWNER', 'MANAGER', 'MEMBER'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- "Which projects is this user in?" — used by every permission check and list query.
CREATE INDEX ix_project_members_user ON project_members (user_id);
