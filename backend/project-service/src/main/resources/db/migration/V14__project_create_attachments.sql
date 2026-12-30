-- Project module: what is known about uploaded files. The content is in the service's folder on the disk, under storage_key.
CREATE TABLE project_attachments (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    project_id          BIGINT       NOT NULL,
    file_name           VARCHAR(255) NOT NULL,
    file_type           VARCHAR(10)  NOT NULL,
    size_bytes          BIGINT       NOT NULL,
    storage_key         VARCHAR(40)  NOT NULL,
    uploaded_by_user_id BIGINT       NOT NULL,
    uploaded_at         DATETIME(6)  NOT NULL,
    -- Set when the file was deleted. The content is gone then.
    deleted_at          DATETIME(6)  NULL,
    deleted_by_user_id  BIGINT       NULL,
    CONSTRAINT pk_project_attachments PRIMARY KEY (id),
    CONSTRAINT uk_project_attachments_key UNIQUE (storage_key),
    CONSTRAINT fk_project_attachments_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT ck_project_attachments_type CHECK (file_type IN ('PDF', 'DOC', 'DOCX', 'XLS', 'XLSX', 'PNG', 'JPG')),
    CONSTRAINT ck_project_attachments_size CHECK (size_bytes > 0),
    CONSTRAINT ck_project_attachments_deleted CHECK ((deleted_at IS NULL) = (deleted_by_user_id IS NULL))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_project_attachments_project ON project_attachments (project_id, deleted_at, uploaded_at);
