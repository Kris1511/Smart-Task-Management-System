-- The audit log can be searched and exported for one project (phase A5): newest first, like the other filters of V18.
CREATE INDEX ix_audit_logs_project ON audit_logs (project_id, occurred_at);
