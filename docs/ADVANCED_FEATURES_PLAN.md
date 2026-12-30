# TaskFlow — Advanced features: analysis and roadmap

Written 2026-12-30 from the code as it is, before any of the 25 advanced features was started. The twelve original phases are in
[DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md). To avoid mixing them up, the new phases are called **A1 to A7**.

**Status:** A1 ✅ (2026-12-30) · A2 ✅ (2026-12-30) · A3–A7 not started. Sections 1 to 3 describe the state before A1.

## 1. The application today

```
Browser ── web app ── /api ──> api-gateway ──> auth-service ─────────> taskflow_auth
                                           ├─> project-service ──────> taskflow_project     Redis: short-lived copies of figures
                                           ├─> task-service ─────────> taskflow_task
                                           └─> notification-service ─> taskflow_notification
```

- **Services:** Spring Boot 4.2 on Java 17. Each service has its own database and checks the token and the caller's rights itself.
  They call each other over HTTP at `/internal/**`, with a service token, timeouts and at most two retries.
- **Data:** 9 tables, created by Flyway (V1–V7). IDs that point into another service are plain columns, never foreign keys.
- **Web app:** React, TypeScript, TanStack Query, Tailwind; black, white and grey design in `frontend/src/index.css`.
- **Tests:** 354 backend, 173 web, 20 in a real browser against the complete system.
- **Delivery:** one Compose file for everything, five GitHub workflows, server scripts with backup, restore and going back. Not yet
  run on GitHub or on a real server.

## 2. The 25 features compared with what exists

| # | Feature | Exists | Missing |
|---|---|---|---|
| 1 | Kanban board | Board with five columns, status picker on each card, rights checked by the server | Drag and drop, filter by person, rules for status changes, messages |
| 2 | Task dependencies | – | All |
| 3 | Recurring tasks | – | All |
| 4 | Time tracking | – | All, including an estimate per task |
| 5 | Comments and mentions | Read and add comments, notification to assignee and reporter | Edit, delete, earlier versions, `@` mentions |
| 6 | Real-time notifications | Notifications in MySQL, unread count, read one or all, types can be switched off. The browser asks regularly | WebSocket, mark as unread, events for priority, overdue, mention and membership |
| 7 | File attachments | – | All |
| 8 | Team workload | Open and overdue tasks per person, four load levels, table on dashboard and team page | Completed tasks, estimated hours, chart, moving tasks between people |
| 9–12 | AI features | – | All |
| 13 | Audit log | History per task: who changed what, from which value to which | Sign-ins, projects, members, files; a central screen with filters |
| 14 | Rate limiting | Failed sign-ins per email and address, `429` with `Retry-After` | In Redis instead of the memory of one instance; limits for other endpoints |
| 15 | Distributed locks | Not needed so far: the only job is protected by a unique key | A Redis lock for the new jobs |
| 16 | Background jobs | Due-soon reminders every 15 minutes | Overdue, recurring tasks, aggregation |
| 17 | Email | – | All |
| 18 | API documentation | `API_CONTRACTS.md`, written by hand, complete | OpenAPI and Swagger UI |
| 19 | Monitoring and logs | Health checks, request ID through all services and in every log line, `monitor.yml` for the server | Logs as JSON, health of MySQL and Redis in detail, metrics |
| 20 | Database migrations | **Done:** Flyway everywhere, Hibernate only validates, tests run against real MySQL | Notes on going back per migration |
| 21 | Two-factor sign-in | – | All (needs 17) |
| 22 | Forgotten password | Administrators can set a new one, users can change their own | Reset by email (needs 17) |
| 23 | Sessions | **Mostly done:** rotating refresh tokens stored as hashes, reuse ends the session, logout, all sessions end after a password change | List of one's sessions, ending a single one |
| 24 | Login activity | – | All |
| 25 | Excel and PDF reports | CSV for projects and tasks, with date and project filter and access rules | Excel, PDF, and the reports on workload, time and audit |

Of the ten new dashboard widgets none exists yet. Figures for overdue tasks, project risk and workload are already calculated and
will be reused, so that all places show the same numbers.

## 3. Weak points found in the existing code

| Finding | Effect | Planned in |
|---|---|---|
| Two people edit the same task or project: the second save silently replaces the first. The table has a version number, but the web app never receives it | Lost changes | A1 for tasks, A2 for projects |
| The board loads at most 100 tasks and says so | Large projects need a filter | Stays, as described |
| An open board does not show what others change until something is clicked | Old picture | A1 (refresh every 30 s), A2 (at once) |
| Events are lost while notification-service is down | Missing notifications. Emails would be lost too | A3 (table of outgoing events) |
| The sign-in limit is kept in the memory of one instance | A second instance doubles the allowed tries | A3 |
| A script error on a page shows the raw error screen of React Router instead of a message with a way back | Users see code | A2 |
| Unused files: demo mode and three screens | None for users | Waiting for approval to delete |

## 4. Things that can go wrong, and how they are handled

- **Existing API answers stay valid.** New fields are added, none is renamed or removed. New request fields are optional.
- **Existing data stays.** Migrations only add tables and columns. No table is dropped or rebuilt.
- **Moving the old data** (`copy-data-to-service-databases.ps1`) recreates the task tables. The new tables point at them, so the
  script has to be adapted in A1.
- **WebSocket and the gateway:** checked in A2: the gateway can pass WebSocket connections on once Spring's WebSocket library is
  added. A separate route in Nginx is not needed; Nginx only has to allow the upgrade.
- **Email and AI need the internet.** In Docker the services have no way out on purpose. Only notification-service (email) and
  ai-service will get one.
- **Files need a place.** The containers have a read-only file system, so attachments need a volume, and the nightly backup must
  include it.
- **Memory:** the system uses about 2.5 GB. One more Java service adds about 0.4 GB; on the 12 GB laptop that is just possible.

## 5. Roadmap

Order as requested. Each phase ends with all tests passing; a feature that is not finished is not reported as finished.

| Phase | Features | Services | New tables | Needs from you |
|---|---|---|---|---|
| **A1** Task management | 1, 2, 3, 4 | task, web | `task_dependencies`, `recurring_tasks`, `task_time_entries`, `task_locks`; columns in `tasks` | – |
| **A2** Collaboration | 5, 6, 7, 8 | task, notification, project, web | `task_attachments`, `project_attachments`, `task_comment_versions`, `task_comment_mentions`; columns in `task_comments` | – |
| **A3** Backend | 13, 14, 15, 16, 17, 18, 19, 20 | all | `audit_logs`, `outgoing_events`, `email_log` | A mail account (SMTP). Until then a local test mailbox |
| **A4** Security | 21, 22, 23, 24 | auth, notification, web | `password_reset_tokens`, `two_factor_codes`, `login_activity` | Works with the mail account of A3 |
| **A5** Reporting | 25, dashboard widgets 1–9 | task, web | – | – |
| **A6** AI | 9, 10, 11, 12, dashboard widget 10 | ai-service (new), web | `ai_requests` | Choice of provider, a key with costs, and consent that task texts are sent to it |
| **A7** Infrastructure | Docker, CI/CD, Ngrok, production check | all | – | GitHub setup, server, address |

### Decisions already made, and why

- **No separate services** for files, audit or email; they belong to the service that owns the data. Only AI gets its own: it needs
  the internet and a key that no other service should have.
- **Refresh tokens stay the session.** `refresh_tokens` already groups them per sign-in, so a second table `user_sessions` would hold
  the same data twice. The list of sessions is built from it.
- **Notification settings stay in `notification_mutes`;** it gets a column for email instead of a new table.
- **Priority recommendation and deadline prediction** are calculated from the project's own figures, with the reasons shown. A
  language model writes texts; it does not invent dates.

## 6. Phase A1 in detail

| Feature | What it does |
|---|---|
| Board | Cards can be dragged; the picker on each card stays for keyboard and touch. The card moves at once and goes back if the server refuses. Filter by person. A message says what happened |
| Status rules | A blocked task must be unblocked before it can be done, and a finished one reopened before it can be blocked. Every other change stays allowed, as today. The server decides and tells the web app which columns are possible |
| Dependencies | "Waits for" and "is needed by", within one project, finish-to-start. Circles are refused, also when two people save at the same moment. A task cannot be done while it waits; managers can do it anyway, which is recorded in the history |
| Recurring tasks | A rule per project: every N days, weeks or months, with time zone, end date, pause, resume and end. A job creates the tasks. A unique key makes a second copy impossible. After an interruption only the latest missed task is created, not all of them |
| Time tracking | Timer or manual entry for people who may change the status. One timer per person, no overlapping entries, both guaranteed by the database. Estimate and actual time on the task, "My time", and a time report per project and person |
| Lost changes | The web app sends the version it was editing. If somebody else saved in between, the answer is `409` and nothing is overwritten |

### Result (2026-12-30)

| Check | Result |
|---|---|
| Backend tests | 396 pass, 134 of them in task-service, against real MySQL |
| Web tests, types, lint, build | 227 pass, no errors |
| Browser tests against the complete system | 28 pass: the 20 from before, and 8 new ones in `frontend/e2e/task-features.spec.ts` |
| Two people at the same moment | Tested for circles, for finishing a task while a dependency is added, and for overlapping time. Without the locks these tests fail |
| Database separation | Each service uses its own tables only, the four new ones included |
| Copying the old data | Tried with sample data: copies into empty databases, refuses to overwrite new data, repeats with `-Replace` |
| Going back | The version from before A1 starts on the new tables |

Known limits:

- The board shows at most 100 tasks and says so.
- On touch screens a card is moved with its menu; dragging needs a mouse.
- The time report has no download yet (A5).
- After a start the first dashboard can take about 20 seconds on a busy laptop, once. Java loads its classes then, and the Redis
  library asks every network card for its address. The page tries again by itself. The end-to-end script therefore makes a first
  request to every part before the browser tests, and a step may take 30 instead of 10 seconds.

## 7. Phase A2 in detail

| Feature | What it does |
|---|---|
| Comments | Authors edit and delete their own comments; the project's managers can delete any. Earlier versions stay readable for everybody who can see the task, so a conversation cannot be rewritten unnoticed. The text of a deleted comment is no longer shown to anyone |
| Mentions | `@Full Name`, because accounts have no user name. The server finds the names itself among the project's active members; a list of people after typing `@` helps. Mentioned people get one notification instead of two |
| Live notifications | A WebSocket through the gateway. The access token travels in the first message, never in the address, and the connection ends when the token does. Without a connection the web app asks regularly, as before |
| New events | Priority changed, overdue, mentioned, added to or removed from a project, project role changed. Notifications can be marked as unread |
| Live board | When something in a project changes, the people who can see it get a signal without content. Their web app then loads the data with their own rights |
| Files | For tasks and projects: PDF, DOC, DOCX, XLS, XLSX, PNG, JPG, up to 10 MB. The server checks the ending and the content, stores the file under a random name on a volume and only the description in MySQL. Whoever can see the task or project can download; the uploader and the managers can replace and delete |
| Workload | Per person: open, overdue and completed tasks and estimated hours, as chart and table. Managers move tasks to another active member of the project, all chosen ones or none |
| Lost changes in projects | As for tasks in A1: `409` instead of overwriting |
| Error screen | A message with a way back instead of React Router's raw error |

### Decisions

- **Plain WebSocket messages, no STOMP:** the server sends five kinds of messages and receives one. A protocol library in the browser
  would only add weight.
- **Who gets a signal is decided at that moment** by asking project-service for the members, not when the connection starts.
- **Files are checked by TaskFlow's own code** (first bytes, and the inner structure of Office files). A detection library would be
  about 100 times larger than the seven types need.
- **No virus scanner.** Files are only passed on as downloads, never opened by the server. A scanner needs about 1 GB of memory.

### Result (2026-12-30)

| Check | Result |
|---|---|
| Backend tests | 498 pass, against real MySQL and Redis |
| Web tests, types, lint, build | @WEB@ pass, no errors |
| Browser tests against the complete system | @E2E@ pass, 9 of them new in `frontend/e2e/collaboration.spec.ts` |
| Complete system in containers | Starts from nothing. The 9 new browser tests pass there too, through Nginx |
| Database separation | Each service uses its own tables only, the four new ones included |
| Interrupted connection | notification-service was restarted while a page was open: the page connected again by itself |
| Backup with files | Rehearsed: files deleted and replaced after the backup are back after the restore; files that no backup needs any more are removed |

Two existing browser tests were adapted: one counts the additional notification "Added to a project", and the drag helper no longer lets the
page scroll while a card is held.

Known limits:

- **No virus scanner**, see above.
- **One notification-service:** the live connections are in its memory. A second instance would need a way to pass messages on.
- **Events are not repeated:** while notification-service is down, notifications for changes made meanwhile are lost, as before. A3 brings a
  table of outgoing events.
- **Two people with the same name** in a project are both told when that name is mentioned.
- **Very slow uploads:** the gateway waits 30 seconds for an answer. Nginx collects an upload first, so in Docker and on the server this does not
  matter; when a tunnel points directly at the gateway, a 10 MB file needs a connection of about 3 Mbit/s.
- **Going back to A1** has effects on notifications and histories, listed in [DATABASE.md](DATABASE.md#going-back).
