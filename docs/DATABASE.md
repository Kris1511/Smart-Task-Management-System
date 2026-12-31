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
    users ||--o{ login_activity : "tried to sign in"
    login_activity |o--o{ two_factor_codes : "waits for"
    users ||--o{ two_factor_codes : "gets by email"
    users ||--o{ password_reset_tokens : "gets by email"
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
    notifications ||--o| email_log : "is also sent as"
    users |o..o{ audit_logs : "did it, or was affected"

    users {
        bigint id PK
        varchar full_name
        varchar email UK
        varchar password_hash
        varchar role "ADMIN, PROJECT_MANAGER, EMPLOYEE"
        varchar job_title
        boolean active
        boolean two_factor_enabled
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
    login_activity {
        bigint id PK
        bigint user_id FK
        datetime occurred_at
        varchar result "SIGNED_IN, WRONG_PASSWORD, CODE_NOT_ENTERED, ..."
        char session_id UK "refresh_tokens.family_id"
        varchar ip_address
        varchar user_agent
        datetime ended_at
        varchar end_reason
    }
    two_factor_codes {
        bigint id PK
        bigint user_id FK
        varchar purpose "SIGN_IN, ENABLE"
        char challenge_hash UK
        char code_hash "of challenge and code together"
        int wrong_attempts
        int times_sent
        bigint sign_in_id FK "login_activity"
        datetime sent_at
        datetime expires_at
    }
    password_reset_tokens {
        bigint id PK
        bigint user_id FK
        char token_hash UK "never the token itself"
        datetime expires_at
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
        boolean in_app_off "A3"
        boolean email_off "A3"
    }
    email_log {
        bigint id PK
        varchar kind "NOTIFICATION, SIGN_IN_CODE, PASSWORD_RESET, ..."
        bigint notification_id FK, UK "one email at most; null for emails about an account"
        bigint recipient_user_id "users"
        varchar status "WAITING, SENDING, SENT, SKIPPED, FAILED"
        int attempts
        datetime next_attempt_at
        datetime sent_at
        varchar last_error
    }
    audit_logs {
        bigint id PK
        char event_id UK "an event that arrives twice counts once"
        varchar action
        datetime occurred_at
        bigint actor_user_id "users; null = unknown or the system"
        varchar subject_type "USER, PROJECT, TASK"
        bigint subject_id "users, projects, tasks"
        varchar subject_name "at that time"
        bigint project_id "projects"
        bigint affected_user_id "users"
        varchar old_value
        varchar new_value
        varchar request_id "as in the log files"
    }
    outgoing_events {
        bigint id PK
        char event_id UK
        varchar kind "TASK, MEMBERSHIP, AUDIT"
        text payload "JSON"
        varchar request_id
        int attempts
        datetime next_attempt_at
        datetime failed_at "given up after 3 days"
        varchar last_error
    }
```

| Database | Tables |
|---|---|
| `taskflow_auth` | `users`, `refresh_tokens`, `login_activity`, `two_factor_codes`, `password_reset_tokens`, `outgoing_events` |
| `taskflow_project` | `projects`, `project_members`, `project_attachments`, `outgoing_events` |
| `taskflow_task` | `tasks`, `task_comments`, `task_comment_versions`, `task_comment_mentions`, `task_attachments`, `task_history`, `task_dependencies`, `recurring_tasks`, `task_time_entries`, `task_locks`, `outgoing_events` |
| `taskflow_notification` | `notifications`, `notification_mutes`, `email_log`, `audit_logs` |

`created_at` and `updated_at` are left out of the diagram.

**`outgoing_events`** exists three times, once in each database whose service has something to tell notification-service. An event is saved in
the same transaction as the change it is about, and deleted once it has arrived, so the table is normally empty. A row with `failed_at` was
given up after 3 days; the *System status* page shows how many there are. To send them again, set `failed_at` to `NULL`, `next_attempt_at` to
now and `created_at` to now.

**`audit_logs`** only grows. A million changes take about 450 MB, indexes included (measured). Nothing deletes old entries. If you have to,
decide on a period first, and do it by hand: `DELETE FROM audit_logs WHERE occurred_at < '2026-01-01' LIMIT 10000`, repeated until
nothing is left.

**`login_activity`** holds network addresses and browser descriptions, which are personal data. The job `account-cleanup` deletes entries after 180 days
(`SIGN_IN_HISTORY_DAYS`), and sessions, codes and links once they have expired.

**Codes and links** are stored as SHA-256 hashes only. A 6-digit code alone could be found out from its hash by trying all million of them; therefore the
hash also covers a random value of 256 bits that only the waiting browser has.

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
| An event that is sent twice makes one audit entry and one notification per person (A3) | `uk_audit_logs_event`, `notifications.dedupe_key` |
| Every session is in the sign-in history once at most, and only a successful sign-in has one (A4) | `uk_login_activity_session`, `ck_login_activity_session` |
| A log entry of an email belongs to a notification, or is about an account (A4) | `ck_email_log_kind` |
| One email at most per notification, and a sent one says when (A3) | `uk_email_log_notification`, `ck_email_log_sent` |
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
| V15, V16, V17 (A3) | auth, project, task | `outgoing_events` |
| V18 (A3) | notification | `audit_logs`, `email_log`; two columns in `notification_mutes`. What somebody has switched off so far stays off |
| V19 (A4) | auth | `login_activity`, `two_factor_codes`, `password_reset_tokens`; `users.two_factor_enabled` (off for everybody); one more reason for ending a session |
| V20 (A4) | notification | `email_log` also has the emails about accounts: `kind`, and `notification_id` may be empty |
| V21 (A5) | notification | An index on `audit_logs (project_id, occurred_at)`, for the filter by project |

V8 to V21 only add. No table is dropped or rebuilt, and existing rows keep their values; the new columns are empty for them, or say what was
true before.

### A new migration

1. Take the next free number of **all** services, and put the service into the name: `V22__task_create_labels.sql`.
2. Only add. The version before must be able to run on the new tables, because going back means starting that version: a new column
   needs a default or allows `NULL`. To rename or remove something, add the new column in one release, and remove the old one in a later one.
3. Add rows for it in `src/test/resources/migration-data/V<number>.sql` of the service. The migration test (`AuthMigrationTest`,
   `ProjectMigrationTest`, …) builds the database step by step, fills it after each step, and fails if a later migration loses or changes a
   row, or if a new table has no rows to check with.
4. Deployment makes a backup first and then runs it by itself when the service starts. Large tables (over a million rows) can take minutes;
   try it with a restored backup before.

### Going back

Migrations only run forward; an applied one is never edited. Going back means starting the earlier **program**, which works with the
newer tables:

- **From A5 to A4:** possible without touching the database and without losing anything; A4 does not notice the new index. To remove it:
  `DROP INDEX ix_audit_logs_project ON taskflow_notification.audit_logs;` and
  `DELETE FROM taskflow_notification.flyway_schema_history WHERE version = '21';`
- **From A4 to A3:** possible without touching the database, but not harmless: A3 knows no two-factor sign-in, so **the password alone is enough for
  everybody** until A4 runs again. Links for a new password do not work, nothing is added to the sign-in history, and a session that is ended works on
  until its access token expires. A3 also does not know `ENDED_BY_USER`; run the `UPDATE` below first, so that a browser whose session was ended this way
  gets the sign-in page and no error. Two-factor sign-in, history and sessions are there again once A4 runs. Concluded from the code, not tried with
  a running A3.
- **From A3 to A2:** possible without touching the database, but not perfect. A2 does not know the three new tables and ignores them:
  nothing is recorded in the audit log meanwhile, there are no emails, and events that are still waiting are sent when A3 runs again.
  Whoever has switched off only the *email* about due or overdue tasks gets no notification about them from A2 either. Everything else works.
- **From A2 to A1:** possible without touching the database, but not perfect. A1 does not know the new kinds of entries, so it cannot
  show what contains one: the notification list of a person who got a `TASK_PRIORITY_CHANGED`, `TASK_MENTIONED`, `TASK_OVERDUE` or
  `PROJECT_…` notification, and the history of a task with a `COMMENT_DELETED` or `ATTACHMENT_…` entry. Deleted comments
  appear as empty ones. Everything else works, and all is well again once A2 runs. Uploaded files stay on the disk.
- **From A1 to the version before:** possible without touching the database (tried 2026-12-30: the earlier task-service starts on
  the A1 tables and is healthy). That version ignores the new tables and columns. It
  cannot show the **history** of a task that has one of the new entries (`ESTIMATE_CHANGED`, `DEPENDENCY_…`); everything else works.
  Recurring tasks are not created and dependencies are not checked until A1 runs again.
- **After damaged data:** restore the backup made before the update, see [DEPLOYMENT.md](DEPLOYMENT.md#backup-and-restore).

To remove what A4 added for good, which deletes the sign-in history and turns two-factor sign-in off for everybody, after a backup and with all services
stopped (tried 2026-12-31 with data in every table; the tables are then exactly those of A3):

```sql
DROP TABLE taskflow_auth.two_factor_codes;
DROP TABLE taskflow_auth.password_reset_tokens;
DROP TABLE taskflow_auth.login_activity;
ALTER TABLE taskflow_auth.users DROP COLUMN two_factor_enabled;
UPDATE taskflow_auth.refresh_tokens SET revoked_reason = 'LOGOUT' WHERE revoked_reason = 'ENDED_BY_USER';
ALTER TABLE taskflow_auth.refresh_tokens DROP CHECK ck_refresh_tokens_reason;
ALTER TABLE taskflow_auth.refresh_tokens ADD CONSTRAINT ck_refresh_tokens_reason CHECK (revoked_reason IS NULL
    OR revoked_reason IN ('ROTATED', 'LOGOUT', 'REUSE_DETECTED', 'ADMIN', 'PASSWORD_CHANGED'));
DELETE FROM taskflow_notification.email_log WHERE kind <> 'NOTIFICATION';
ALTER TABLE taskflow_notification.email_log DROP CHECK ck_email_log_kind;
SET SESSION foreign_key_checks = 0; -- otherwise MySQL refuses to change a column with a foreign key
ALTER TABLE taskflow_notification.email_log DROP COLUMN kind, MODIFY COLUMN notification_id BIGINT NOT NULL;
SET SESSION foreign_key_checks = 1;
DELETE FROM taskflow_auth.flyway_schema_history WHERE version = '19';
DELETE FROM taskflow_notification.flyway_schema_history WHERE version = '20';
```

To remove what A3 added for good as well, which deletes the audit log, after a backup and with all services stopped (tried 2026-12-31 with data in
every table; the tables are then exactly those of A2):

```sql
DROP TABLE taskflow_auth.outgoing_events;
DROP TABLE taskflow_project.outgoing_events;
DROP TABLE taskflow_task.outgoing_events;
DROP TABLE taskflow_notification.email_log;
DROP TABLE taskflow_notification.audit_logs;
DELETE FROM taskflow_notification.notification_mutes WHERE NOT in_app_off;
ALTER TABLE taskflow_notification.notification_mutes DROP CHECK ck_notification_mutes_type;
ALTER TABLE taskflow_notification.notification_mutes DROP COLUMN in_app_off, DROP COLUMN email_off;
ALTER TABLE taskflow_notification.notification_mutes ADD CONSTRAINT ck_notification_mutes_type CHECK (type IN ('TASK_STATUS_CHANGED',
    'TASK_PRIORITY_CHANGED', 'TASK_UPDATED', 'TASK_COMMENTED', 'TASK_MENTIONED', 'TASK_DUE_SOON', 'TASK_OVERDUE'));
DELETE FROM taskflow_auth.flyway_schema_history WHERE version = '15';
DELETE FROM taskflow_project.flyway_schema_history WHERE version = '16';
DELETE FROM taskflow_task.flyway_schema_history WHERE version = '17';
DELETE FROM taskflow_notification.flyway_schema_history WHERE version = '18';
```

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
