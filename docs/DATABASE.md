# TaskFlow — Database

MySQL 8.4, one database and one MySQL account per service. A service reads and writes only its own database; its account has no
rights on the others. `infrastructure/scripts/check-database-isolation.ps1` proves it.

- **Every change is a Flyway migration** in `backend/<service>/src/main/resources/db/migration`. The numbers are shared by all
  services and never used twice. Hibernate only checks that tables and classes fit; it changes nothing.
- **IDs of another service** (dotted lines below) are plain columns without a foreign key. The service that owns them is asked over HTTP.
- **Times** are UTC (`DATETIME(6)`), calendar dates are `DATE`.
- Projects, tasks and comments are only marked as deleted (`deleted_at`).
- **Uploaded files** are not in MySQL. It holds their name, size and type; the content is in a folder of the service, under
  `storage_key` (a random name). See [README](../README.md#uploaded-files).

## Diagram

Solid lines are foreign keys, dotted lines are IDs that belong to another service.

```mermaid
erDiagram
    users ||--o{ refresh_tokens : "signs in with"
    users ||..o{ projects : "owns"
    users ||..o{ project_members : "is"
    projects ||--o{ project_members : "has"
    projects ||--o{ project_attachments : "has"
    projects ||..o{ tasks : "contains"
    projects ||..o{ recurring_tasks : "contains"
    users |o..o{ tasks : "is assigned to, reports"
    tasks ||--o{ task_comments : "has"
    task_comments ||--o{ task_comment_versions : "said before"
    task_comments ||--o{ task_comment_mentions : "addresses"
    users ||..o{ task_comment_mentions : "is mentioned"
    tasks ||--o{ task_attachments : "has"
    tasks ||--o{ task_history : "has"
    tasks ||--o{ task_dependencies : "must be done first (predecessor)"
    tasks ||--o{ task_dependencies : "waits (successor)"
    recurring_tasks |o--o{ tasks : "creates"
    tasks ||--o{ task_time_entries : "has"
    users ||..o{ task_time_entries : "records"
    users ||..o{ notifications : "receives"
    users ||..o{ notification_mutes : "switches off"

    users {
        bigint id PK
        varchar full_name
        varchar email UK
        varchar password_hash
        varchar role "ADMIN, PROJECT_MANAGER, EMPLOYEE"
        varchar job_title
        boolean active
    }
    refresh_tokens {
        bigint id PK
        bigint user_id FK
        char token_hash UK "never the token itself"
        char family_id "one sign-in"
        datetime expires_at
        datetime revoked_at
        varchar revoked_reason
    }
    projects {
        bigint id PK
        varchar name
        varchar description
        bigint owner_user_id "users"
        varchar status
        date start_date
        date end_date
        bigint version
        datetime deleted_at "archived"
    }
    project_members {
        bigint id PK
        bigint project_id FK "unique with user_id"
        bigint user_id "users"
        varchar project_role "OWNER, MANAGER, MEMBER"
    }
    project_attachments {
        bigint id PK
        bigint project_id FK
        varchar file_name
        varchar file_type "PDF, DOC, DOCX, XLS, XLSX, PNG, JPG"
        bigint size_bytes
        varchar storage_key UK "where the content is"
        bigint uploaded_by_user_id "users"
        datetime uploaded_at
        datetime deleted_at "content deleted"
        bigint deleted_by_user_id "users"
    }
    tasks {
        bigint id PK
        bigint project_id "projects"
        varchar title
        varchar description
        bigint assignee_user_id "users"
        bigint reporter_user_id "users"
        varchar status
        varchar priority
        datetime due_at
        datetime completed_at "set exactly while DONE"
        int estimated_minutes "A1"
        bigint recurring_task_id FK "A1, unique with occurrence_date"
        date occurrence_date "A1"
        bigint version
        datetime deleted_at
    }
    task_comments {
        bigint id PK
        bigint task_id FK
        bigint author_user_id "users"
        varchar body "empty when deleted"
        datetime edited_at "A2"
        datetime deleted_at "A2"
        bigint deleted_by_user_id "A2, users"
    }
    task_comment_versions {
        bigint id PK
        bigint comment_id FK
        varchar body "an earlier text"
        datetime written_at
        datetime replaced_at
    }
    task_comment_mentions {
        bigint comment_id PK, FK
        bigint user_id PK "users"
        varchar name "as written in the comment"
    }
    task_attachments {
        bigint id PK
        bigint task_id FK
        varchar file_name "the rest as in project_attachments"
        varchar storage_key UK
        bigint uploaded_by_user_id "users"
        datetime deleted_at
    }
    task_history {
        bigint id PK
        bigint task_id FK
        bigint actor_user_id "users"
        varchar type
        varchar old_value
        varchar new_value
    }
    task_dependencies {
        bigint id PK
        bigint predecessor_task_id FK "must be done first"
        bigint successor_task_id FK "unique with predecessor"
        bigint created_by_user_id "users"
    }
    recurring_tasks {
        bigint id PK
        bigint project_id "projects"
        varchar title
        bigint assignee_user_id "users"
        varchar priority
        int estimated_minutes
        varchar frequency "DAILY, WEEKLY, MONTHLY"
        int interval_count
        date start_date
        date end_date
        varchar time_zone
        int create_days_before
        varchar status "ACTIVE, PAUSED, ENDED"
        date next_date
        datetime next_run_at
        bigint version
    }
    task_time_entries {
        bigint id PK
        bigint task_id FK
        bigint user_id "users"
        datetime started_at
        datetime ended_at "null = the timer runs"
        bigint duration_seconds "calculated by MySQL"
        bigint running_user_id UK "calculated: one timer per person"
        boolean manual
        varchar note
    }
    task_locks {
        varchar name PK "no data, see below"
    }
    notifications {
        bigint id PK
        bigint recipient_user_id "users"
        varchar type
        varchar title
        varchar message
        varchar reference_type "TASK, PROJECT or null"
        bigint reference_id "tasks, projects"
        boolean is_read
        varchar dedupe_key UK
    }
    notification_mutes {
        bigint user_id PK "users"
        varchar type PK
    }
```

| Database | Tables |
|---|---|
| `taskflow_auth` | `users`, `refresh_tokens` |
| `taskflow_project` | `projects`, `project_members`, `project_attachments` |
| `taskflow_task` | `tasks`, `task_comments`, `task_comment_versions`, `task_comment_mentions`, `task_attachments`, `task_history`, `task_dependencies`, `recurring_tasks`, `task_time_entries`, `task_locks` |
| `taskflow_notification` | `notifications`, `notification_mutes` |

`created_at` and `updated_at` are left out of the diagram.

## Rules the database itself keeps

| Rule | How |
|---|---|
| One account per email address, one membership per person and project | unique keys |
| Only the known statuses, priorities, roles and types | `CHECK` constraints |
| A recurring task creates one task per date, even if two instances run the job at the same moment | `uk_tasks_occurrence` |
| One running timer per person | `uk_task_time_entries_running` on a calculated column |
| A comment, or a file, that is deleted says when and by whom | `ck_task_comments_deleted`, `ck_…_attachments_deleted` |
| Two files never share the same content on the disk | `uk_…_attachments_key` |
| One due-soon and one overdue notice per task and due time | unique `notifications.dedupe_key` |
| A task does not wait for itself, and not twice for the same one | `ck_task_dependencies_self`, `uk_task_dependencies_pair` |

Two rules need a look at several rows: tasks must not wait for each other in a circle, and a person's time entries must not
overlap. For these, `task_locks` holds one row per project or person, which a transaction locks before it looks. The rows carry no
information and may be deleted at any time.

## Migrations

| Version | Service | What |
|---|---|---|
| V1, V2, V6 | auth | `users`; `refresh_tokens`; one more reason for ending a session |
| V3 | project | `projects`, `project_members` |
| V4 | task | `tasks`, `task_comments`, `task_history` |
| V5, V7 | notification | `notifications`; `notification_mutes` |
| V8 (A1) | task | `task_dependencies`, `task_locks`; four more history types |
| V9 (A1) | task | `recurring_tasks`; `tasks.recurring_task_id`, `tasks.occurrence_date` |
| V10 (A1) | task | `task_time_entries`; `tasks.estimated_minutes` |
| V11 (A2) | notification | Six more notification types. Whoever had switched off "task updated" also gets "priority changed" switched off, because the first included the second until now |
| V12 (A2) | task | `task_comment_versions`, `task_comment_mentions`; three columns in `task_comments`; one more history type |
| V13 (A2) | task | `task_attachments`; three more history types |
| V14 (A2) | project | `project_attachments` |

V8 to V14 only add. No table is dropped or rebuilt, and existing rows keep their values; the new columns are empty for them.

### Going back

Migrations only run forward; an applied one is never edited. Going back means starting the earlier **program**, which works with the
newer tables:

- **From A2 to A1:** possible without touching the database, but not perfect. A1 does not know the new kinds of entries, so it cannot
  show what contains one: the notification list of a person who got a `TASK_PRIORITY_CHANGED`, `TASK_MENTIONED`, `TASK_OVERDUE` or
  `PROJECT_…` notification, and the history of a task with a `COMMENT_DELETED` or `ATTACHMENT_…` entry. Deleted comments
  appear as empty ones. Everything else works, and all is well again once A2 runs. Uploaded files stay on the disk.
- **From A1 to the version before:** possible without touching the database (tried 2026-12-30: the earlier task-service starts on
  the A1 tables and is healthy). That version ignores the new tables and columns. It
  cannot show the **history** of a task that has one of the new entries (`ESTIMATE_CHANGED`, `DEPENDENCY_…`); everything else works.
  Recurring tasks are not created and dependencies are not checked until A1 runs again.
- **After damaged data:** restore the backup made before the update, see [DEPLOYMENT.md](DEPLOYMENT.md#backup-and-restore).

To remove the A1 tables for good, which deletes their data and is hardly ever useful, on `taskflow_task` after a backup and with
task-service stopped:

```sql
ALTER TABLE tasks DROP FOREIGN KEY fk_tasks_recurring_task;
ALTER TABLE tasks DROP CHECK ck_tasks_occurrence, DROP CHECK ck_tasks_estimate, DROP INDEX uk_tasks_occurrence,
    DROP COLUMN recurring_task_id, DROP COLUMN occurrence_date, DROP COLUMN estimated_minutes;
DROP TABLE task_time_entries, recurring_tasks, task_dependencies, task_locks;
DELETE FROM task_history WHERE type IN ('ESTIMATE_CHANGED', 'DEPENDENCY_ADDED', 'DEPENDENCY_REMOVED', 'DEPENDENCY_OVERRIDDEN');
ALTER TABLE task_history DROP CHECK ck_task_history_type;
ALTER TABLE task_history ADD CONSTRAINT ck_task_history_type CHECK (type IN ('CREATED', 'DETAILS_CHANGED', 'STATUS_CHANGED',
    'PRIORITY_CHANGED', 'ASSIGNEE_CHANGED', 'DUE_DATE_CHANGED', 'DELETED'));
DELETE FROM flyway_schema_history WHERE version IN ('8', '9', '10');
```
