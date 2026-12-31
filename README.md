# TaskFlow — Smart Task Management System

A web application for teams to create projects, assign and track tasks, monitor deadlines and workload,
and receive notifications in the app and by email.

- **Frontend:** React + Vite + TypeScript, React Router, TanStack Query, Tailwind CSS, Recharts
- **Backend:** Java 17, Spring Boot 4.2, Spring Security + JWT, Spring Data JPA, Flyway
- **Data:** MySQL 8, Redis
- **Delivery:** Docker Compose, GitHub Actions, Nginx

Requirements: [docs/SRS_v1.0.pdf](docs/SRS_v1.0.pdf) · Plan and phase status: [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md) ·
Advanced features: [docs/ADVANCED_FEATURES_PLAN.md](docs/ADVANCED_FEATURES_PLAN.md) · Database: [docs/DATABASE.md](docs/DATABASE.md) ·
CI, releases, server, backups and monitoring: [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) ·
Agent rules: [CLAUDE.md](CLAUDE.md)

## Status

| Phase | State |
|---|---|
| 0 — Discovery & plan | Done |
| 1 — Frontend foundation | Done — shell, routes, UI kit, login UI, dashboard widgets (demo data only) |
| 2 — Backend foundation | Done — Spring Boot app, MySQL + Flyway, error handling, health, test baseline |
| 3 — Authentication & authorization | Done — login, JWT + rotating refresh cookie, rate limiting, roles, user management |
| 4 — Projects & membership | Done — project CRUD + archive/restore, membership with project roles, people picker |
| 5 — Tasks & workflow | Done — task CRUD, assignment, status workflow, comments, history, list/board, filters, project progress |
| 6 — Dashboard & notifications | Done — live dashboard (time-zone aware), in-app notifications with unread badge, due-soon reminders |
| 7 — Remaining screens | Done — analytics with trends, calendar, team members and workload, reports (Admin/PM), profile and password change, notification and calendar settings, help |
| 8 — Services & gateway | Done — gateway and four services with a database each, script to move existing data, end-to-end tests in a real browser |
| 9 — Redis cache | Done — dashboard, task counts and project details cached for a short time, cleared by every change; works without Redis |
| 10 — Docker and Ngrok | Done — the whole system starts with one command; see [Run everything in Docker](#run-everything-in-docker) |
| 11 — CI/CD | Workflows written and rehearsed on a computer; they run on GitHub once they are pushed and the [setup](docs/DEPLOYMENT.md#one-time-setup) is done |
| 12 — Production readiness | Server setup, HTTPS, firewall, backups, restore and monitoring written and rehearsed on a simulated server; open: a real server and address |
| A1 — Task management | Done — drag and drop on the board, dependencies, recurring tasks, time tracking with a report, protection against lost changes |
| A2 — Collaboration | Done — live notifications and boards, comments with mentions, files on tasks and projects, team workload with moving of tasks |
| A3 — Backend | Done — audit log, request limits, background jobs with locks, emails, a page about the API, system status, logs as JSON; real emails need a mail account |
| A4 — Security | Done — two-factor sign-in with codes by email, forgotten passwords, sessions that can be ended, sign-in history; needs the same mail account |
| A5 — Reporting | Done — seven reports as Excel and PDF, employee productivity, nine more dashboard widgets, performance figures in Analytics |
| A6–A7 — More advanced features | Not started; see the [roadmap](docs/ADVANCED_FEATURES_PLAN.md) |

API contracts: [docs/API_CONTRACTS.md](docs/API_CONTRACTS.md), and to read and try out in the browser at `/api/docs` on the gateway
(in development; see [API page](#api-page))

## Prerequisites

| Tool | Version |
|---|---|
| Node.js | 20+ (tested with 22) |
| Java | 17+ |
| Docker Desktop | Running, for MySQL / Redis |

Maven is **not** required globally — the backend ships a Maven Wrapper (`mvnw`, downloads Maven 3.10 on first use).

## Run everything in Docker

The shortest way to a running TaskFlow; needs only Docker Desktop, about 2.5 GB of free memory, and ports 3307, 5173, 6379 and
8080. From the repository root:

```bash
# 1. Settings: copy, then replace every placeholder (the comments in the file say how to make each value)
cp .env.example .env

# 2. Build the images and start everything; --wait returns when all parts are healthy. The first build downloads the
#    libraries and takes several minutes, a start one to five.
docker compose --env-file .env -f infrastructure/docker-compose.yml up -d --build --wait
```

Open http://localhost:5173 and sign in with `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` (see
[Signing in](#signing-in)). Use Chrome, Edge or Firefox: Safari may refuse the secure session cookie on
`http://localhost`.

| To | Run `docker compose --env-file .env -f infrastructure/docker-compose.yml …` |
|---|---|
| See the state | `ps` |
| Read the logs of one part | `logs -f task-service` |
| Rebuild after a change | `up -d --build --wait` |
| Stop, keeping the data | `down` (**never** add `-v`: that deletes the database and all uploaded files) |

What starts: MySQL, Redis, `db-setup` (creates the services' databases and accounts, then ends), the four services, the gateway
and the web app. If something does not start, `logs db-setup` and the log of that service name the missing setting.

- It is the same configuration as in production (profile `prod`), without HTTPS.
- Programs run as ordinary users on a read-only file system. The web app has no connection to MySQL and Redis, the gateway only to
  Redis. Only `notification-service` can reach the internet, for emails. Every published port is reachable from this computer only.
- The logs are JSON. For reading them yourself put `LOG_FORMAT=` (empty) into `.env`.
- Run either this or the development setup below, not both: they use the same ports. They share the same database.
- If you used TaskFlow up to Phase 7, its data has to be moved first: do steps 1 and 2 of the setup below, then come back here.
  Until then `db-setup` refuses to start (`WITHOUT_OLD_DATA=yes` in `.env` starts empty on purpose).

### Showing it to someone outside (Ngrok)

For a short test with **made-up data** only, never as hosting. Needs an [ngrok](https://ngrok.com) account and its token set up
once with `ngrok config add-authtoken`.

```bash
ngrok http 127.0.0.1:8080 --inspect=false    # prints a public https:// address; stop it with Ctrl+C when done
                                             # (the free plan has one address, so one tunnel at a time)
```

This publishes the API gateway and nothing else: MySQL, Redis, the services and their `/internal` paths stay unreachable, and
sign-in is required as always. Of the management endpoints only `/actuator/health` answers, with nothing but the status. Check it from another network with
`curl https://<address>/api/auth/me`, which must answer `401`. Point the tunnel at port 5173 instead to show the web app; then
add the `https://` address to `CORS_ALLOWED_ORIGINS` and start again.

## Local setup

For working on the code: MySQL and Redis in Docker, everything else directly on this computer.

The backend is a gateway on 8080 and four services (`auth-service` on 8081, `project-service` on 8082, `task-service` on
8083 and `notification-service` on 8084), each service with its own database (see [Architecture](#architecture)). The last
version that runs as one application is commit `a7a7cf5` (Phase 7).

Run every command from the repository root unless stated otherwise.

```bash
# 1. Environment — copy, then replace every placeholder with a long random value.
#    JWT_SECRET: openssl rand -base64 48
#    INTERNAL_TOKEN_SECRET: a different openssl rand -base64 48
#    AUTH_ / PROJECT_ / TASK_ / NOTIFICATION_DB_PASSWORD: one value per service, openssl rand -base64 24
#    BOOTSTRAP_ADMIN_EMAIL / BOOTSTRAP_ADMIN_PASSWORD: the first administrator (see "Signing in")
cp .env.example .env

# 2. Database and cache (MySQL 8.4 on 127.0.0.1:3307 and Redis on 127.0.0.1:6379, both in Docker)
docker compose --env-file .env -f infrastructure/docker-compose.yml up -d mysql redis
docker compose --env-file .env -f infrastructure/docker-compose.yml ps     # wait for "healthy"

#    One database and one MySQL account per service (safe to re-run; taskflow_db is not touched)
powershell -ExecutionPolicy Bypass -File infrastructure/scripts/provision-service-databases.ps1

#    Only if you used TaskFlow up to Phase 7: stop that version, then copy its data, before step 3 (see "Moving existing data")
powershell -ExecutionPolicy Bypass -File infrastructure/scripts/copy-data-to-service-databases.ps1

# 3. Backend — starts the gateway and the four services in the background and waits until they are healthy. Builds them the
#    first time; after changing backend code, add -Build. Logs: .run/logs
powershell -ExecutionPolicy Bypass -File infrastructure/scripts/start-backend.ps1
#    Stop them again with: powershell -ExecutionPolicy Bypass -File infrastructure/scripts/stop-backend.ps1

# 4. Frontend (http://localhost:5173) — in another terminal, from the repository root; proxies /api to the gateway on 8080
cd frontend
npm install
npm run dev
```

Check the gateway: `curl http://localhost:8080/actuator/health` → `{"status":"UP",...}`; 8081–8084 are the services. In the
`dev` profile the services accept connections from this computer only; everything else goes through the gateway.

The scripts are for Windows PowerShell. Elsewhere, or to run a service in a terminal of its own, start each module by hand
as shown under [Backend](#backend), in any order.

### Moving existing data

Up to Phase 7 all data was in one database, `taskflow_db`; no service uses it any more.
`copy-data-to-service-databases.ps1` copies it to the services' databases: users and sessions, projects and members, tasks
with comments and history, notifications and preferences. IDs and passwords stay the same. It only reads `taskflow_db`,
which stays as a backup, and compares every copied table with the original by row count and checksum.

- A `.env` from Phase 7 needs five more values first: the four `…_DB_PASSWORD` settings and `INTERNAL_TOKEN_SECRET`
  (see `.env.example`). Then run `provision-service-databases.ps1`.
- Run it **before** the services start for the first time. `start-backend.ps1` refuses to start while there is uncopied data
  (`-WithoutOldData` starts empty on purpose).
- Stop the old application first; the script refuses to run while it is connected.
- It copies nothing if a service database already holds data. `-Replace` **deletes** what the service databases hold and
  copies again: anything added since the first copy is lost.

### Signing in

On its first start against an **empty** database `auth-service` creates one ADMIN from
`BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` (8–64 characters, mixing letters with digits or
symbols). Once any user exists these variables are ignored; remove the password from `.env` afterwards.
Sign in at http://localhost:5173 with that account and add everyone else under **User Management**.

Sessions: the access token (15 min) lives in memory; an HttpOnly refresh cookie (7 days, rotated on every
use) restores the session after a reload. Five failed sign-ins for one email (or twenty from one IP) within
15 minutes block further attempts for that window. See also [Request limits](#request-limits).

Under *Profile → Security* everybody can:

- **turn on two-factor sign-in:** a 6-digit code by email, in addition to the password. It is valid for 10 minutes and five tries;
- **see where they are signed in,** and end other sessions. All services refuse an ended session at once;
- **look at their sign-in history:** time, result, device and network address of every attempt, and how the session ended.

*Forgot your password?* on the sign-in page sends a link that works once, for 30 minutes. Both the codes and the link need [emails](#emails). Without
them, and for people who get no codes any more, administrators set a new password or turn two-factor sign-in off under **User Management**, where
they also see each account's sign-in history. If the only administrator is locked out: [Locked out](docs/DEPLOYMENT.md#locked-out).

Stop the database and the cache with `docker compose --env-file .env -f infrastructure/docker-compose.yml down`
(data is kept in the `taskflow_mysql_data` volume; **do not** add `-v` unless you want to delete it).

### Settings

All settings are environment variables. [.env.example](.env.example) lists them with a comment each; copy it to `.env`, which Git ignores.
Programs on this computer and Docker Compose read that file. Secrets belong there and nowhere else.

| Setting | Needed | What |
|---|---|---|
| `MYSQL_HOST`, `MYSQL_PORT`, `MYSQL_ROOT_PASSWORD`, `MYSQL_DATABASE`, `MYSQL_USERNAME`, `MYSQL_PASSWORD` | yes | The MySQL container and the old single database |
| `AUTH_DB_PASSWORD`, `PROJECT_DB_PASSWORD`, `TASK_DB_PASSWORD`, `NOTIFICATION_DB_PASSWORD` | yes | One MySQL account per service |
| `JWT_SECRET`, `INTERNAL_TOKEN_SECRET` | yes | Sign the tokens of people and of services; must differ |
| `JWT_ISSUER`, `JWT_ACCESS_TOKEN_TTL_SECONDS` | – | `taskflow`, 900 |
| `SIGN_IN_HISTORY_DAYS` | – | How long the sign-in history is kept: 180 |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD`, `BOOTSTRAP_ADMIN_NAME` | first start | The first administrator |
| `CORS_ALLOWED_ORIGINS` | yes | Exact address of the web app |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | – | The password is required in production |
| `FILES_DIR` | – | Folder for uploaded files outside Docker |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SECURITY`, `MAIL_FROM`, `APP_URL` | – | [Emails](#emails); without `MAIL_HOST` there are none, and no two-factor sign-in and no link for a forgotten password |
| `RATE_LIMIT_…`, `RATE_LIMITS_ENABLED` | – | [Request limits](#request-limits) |
| `API_DOCS_ENABLED` | – | The [API page](#api-page) in Docker |
| `LOG_FORMAT` | – | Docker only: `ecs` (JSON, default) or empty (plain lines) |
| `GATEWAY_PORT`, `WEB_PORT`, `MAILBOX_SMTP_PORT`, `MAILBOX_WEB_PORT`, `VITE_API_BASE_URL` | – | Ports on this computer, and where the web app looks for the API |

## Architecture

```
Browser ── web app (5173) ── /api ──> api-gateway (8080)
                                        ├─> auth-service (8081) ──────────> taskflow_auth
                                        ├─> project-service (8082) ───────> taskflow_project
                                        ├─> task-service (8083) ──────────> taskflow_task
                                        └─> notification-service (8084) ──> taskflow_notification
                                                                       └──> mail server
```

The gateway is the only entry point: it forwards a fixed list of `/api` paths and answers `404` to everything else. It makes
no access decisions; every service checks the token and the caller's rights itself. No service reads another's database: its
MySQL account has no rights there, and what it needs it asks for over HTTP.

| Service | Asks | While it is down |
|---|---|---|
| `auth-service` | tells `notification-service` what belongs into the audit log, and has it send codes and links | No sign-in and no session renewal; pages that show people or check accounts answer `503` |
| `project-service` | `auth-service` for names and accounts; `task-service` to unassign a member who is being removed; tells `notification-service` what has changed | Projects, tasks, dashboard, team, analytics and reports answer `503`: access is never assumed |
| `task-service` | `project-service` for access; `auth-service` for names and accounts; sends task events to `notification-service` | Tasks, dashboard, team, analytics and reports answer `503`, and no project member can be removed |
| `notification-service` | `auth-service` for names and accounts; `task-service` for tasks that are due soon or overdue; `project-service` for who may hear of a change; all three for how they are doing | Everything else works, but nothing arrives live. Notifications, emails and audit entries for changes made meanwhile come when it is back. Whoever uses two-factor sign-in cannot sign in, and there are no links for forgotten passwords |

**Calls between services** go to `/internal/**`, which the gateway never forwards, with a short-lived service token signed
with `INTERNAL_TOKEN_SECRET` (never a user's token). Each attempt waits at most 2 s for the connection and 5 s for the answer,
with at most two retries, and only where repeating is safe. If the other service does not answer, the request fails with
`503 SERVICE_UNAVAILABLE`.

**Events are the exception.** What `notification-service` has to know is saved in the table `outgoing_events` in the same transaction as the change
itself, then sent in the background, and repeated with growing pauses until it has arrived (given up after 3 days). So a
missing notification service never delays or fails a change, and nothing gets lost. An event that arrives twice counts once. Codes and links are no
events: they are handed over directly and never saved, because they are secret.

### Live updates

An open page keeps a WebSocket to `notification-service`, through the gateway (`/api/notifications/live`, described in the
[API contracts](docs/API_CONTRACTS.md#live-updates-implemented--a2)). Over it come new notifications, the unread count, and the signal
"something in project 7 has changed", after which the page loads its data again with its own rights. Without the connection everything
works as well: the page then asks regularly, and connects again by itself.

The connections are held in the memory of one `notification-service`. A second instance would need a way to pass messages on, for example
Redis; that is not built.

### Uploaded files

`task-service` and `project-service` each keep the files of their own tasks and projects in a folder of their own, under random names; MySQL
holds only what is known about them. The folder is `FILES_DIR`, by default `.data/files` in the repository (git-ignored). In Docker these are
the volumes `taskflow_task_files` and `taskflow_project_files`. If you copy or move your database, take this folder along.

Limits are in `taskflow-files-defaults.yml` in `taskflow-common`: 10 MB per file, 50 files per task or project, and 500 MB that must stay free
on the disk. Files are checked by their content and only ever sent as downloads. There is **no virus scanner**: treat files from others
with the same care as those in an email.

### Cache

Redis holds short-lived copies of figures that are read often and take several queries. MySQL stays the source of truth.

| Key | What | Used by | Lives at most |
|---|---|---|---|
| `dashboard:user:{userId}` | The user's dashboard | `GET /api/dashboard/summary` | 45 s |
| `dashboard:insights:user:{userId}` | The other widgets: deadlines, trends, risks, effort | `GET /api/dashboard/insights` | 45 s |
| `project:{projectId}:task-summary` | Task counts of a project | `GET /api/tasks/progress` | 45 s |
| `project:{projectId}` | Owner name and member count of a project | `GET /api/projects`, `GET /api/projects/{id}` | 2 min |
| `project:{projectId}:changed` | A random mark, replaced after every change to the project, its members or its tasks | all of the above | 30 min |

- **Changes show at once.** A copy is stored with the marks that were there before it was computed, and it counts only while they
  are the same. So one mark clears the copies of everybody who sees the project, and a copy made while somebody was saving is
  never used.
- **Access is never cached.** What the caller may see is asked first, every time; only the figures come from the cache.
- **What can lag:** a changed user name, job title or deactivated account, on a dashboard for up to 45 s, as a project's owner
  for up to 2 min. Newly recorded time, in the dashboard's comparison with the estimates, for up to 45 s.
- **Without Redis** everything is computed from MySQL, request limits are counted by each instance for itself, and background jobs run without a
  lock, which is safe. A service whose Redis stops answering loses at most half a second per
  question, logs the loss once, and uses the cache again as soon as it is back. Changes saved in between can be missing from an older
  copy until it expires, 45 s for dashboards and task counts.

The code is `ProjectCache` in `taskflow-common`; lifetimes and limits are in `taskflow-cache-defaults.yml`. New code that changes
a project, its members or its tasks must call `projectChanged`. To look inside:
`docker compose --env-file .env -f infrastructure/docker-compose.yml exec redis redis-cli --scan`
(add `--askpass` before `--scan` if `REDIS_PASSWORD` is set). Besides the keys above there are `limit:…` ([request limits](#request-limits)),
`lock:…` ([background jobs](#background-jobs)) and `ended-session:…`: sessions that have ended, for as long as an access token of them could still
be valid. Without Redis such a token works until it expires, after 15 minutes at the latest.

### Emails

`notification-service` also sends four kinds of notifications by email: a task was assigned to you, is due soon, is overdue, and you were added to
a project. Everybody chooses under *Settings* which ones. Rules: [API contracts](docs/API_CONTRACTS.md#emails-implemented--a3). Codes for two-factor
sign-in, links for forgotten passwords and warnings about the account are sent as well and cannot be switched off.

- **For real emails** fill in the `MAIL_…` settings with what your mail provider gives you, and `APP_URL` with the address of the web app. Keep the
  password in `.env` only. Without `MAIL_HOST` the feature is off, and the settings page does not mention it.
- **To try it out without sending anything,** start the mailbox. It accepts every email and shows it at http://localhost:8025:

  ```bash
  docker compose --env-file .env -f infrastructure/docker-compose.yml up -d mailbox
  ```

  Then in `.env`: `MAIL_HOST=localhost` (`mailbox` if the services run in Docker too), `MAIL_PORT=1025`, `MAIL_SECURITY=none`,
  `MAIL_FROM=TaskFlow <taskflow@example.com>`, and start the services again.
- The texts are in `backend/notification-service/src/main/resources/mail`, one file each for HTML and plain text.

### Audit log and system status

Two pages for administrators, under *Audit Log* and *System Status*:

- **Audit log:** who did what, and when, in all services: sign-ins, accounts, projects, members, tasks and files, with filters. Entries cannot be
  changed or deleted. Passwords, tokens and the text of comments are never in it.
- **System status:** which services answer, whether they reach MySQL and Redis, their memory, the last run of each background job, and whether
  events or emails are waiting.

### Background jobs

| Job | Service | How often | What |
|---|---|---|---|
| `recurring-tasks` | task | every minute | Creates the tasks that are due from recurring tasks |
| `due-soon`, `overdue` | notification | every 15 minutes | Reminders before the due date, notices after it |
| `emails` | notification | every 15 seconds | Sends what is waiting |
| `outgoing-events` | auth, project, task | every minute | Sends events that did not arrive at once |
| `account-cleanup` | auth | every 6 hours | Deletes expired sessions, codes and links, and sign-ins older than 180 days |

Every job takes a lock in Redis first, so that only one instance works on it. The lock carries a random value, only its owner can release it, and it
ends by itself if the owner dies. It only saves work: two instances doing the same job at once would still create nothing twice, because unique keys
in MySQL prevent it.

A project's progress is **not** calculated by a job. It is counted when somebody looks and kept for 45 seconds, so it is always right, and
nothing is calculated for projects nobody opens.

### Request limits

Too many requests get the answer `429` and the time to wait. The gateway counts per network address (sign-ins, forgotten passwords, sessions, everything), the services per
signed-in user (changes, uploads, downloads, passwords). The numbers and their settings are in the
[API contracts](docs/API_CONTRACTS.md#limits-implemented--a3). They are far above what a person does; change them if a program uses the API.

### Logs

Every line belongs to a request or a job and carries its ID; the same ID goes through all services, is in the answer's `X-Request-Id`, and in the
audit log. The gateway writes one line per request: method, path, status and time, without the query, because people search for names. Passwords,
tokens and request bodies are never written.

In Docker the logs are JSON in the ECS format (`LOG_FORMAT`), one object per line, which log collectors such as Elasticsearch, Loki or a hosting
provider's service read without further rules. TaskFlow does not bring one along, because it needs a lot of memory of its own. To find a request in all
services without one:

```bash
docker compose --env-file .env -f infrastructure/docker-compose.yml logs --no-log-prefix | grep <request ID>
```

### API page

http://localhost:8080/api/docs lists every public endpoint, with its fields, examples and possible errors, and can call it. It is on when the
services run with `start-backend.ps1` or the profile `dev`; in Docker only with `API_DOCS_ENABLED=true`. Choose the service at the top right, get a token with
*POST /api/auth/login*, press *Authorize* and paste the `accessToken`.

## Backend

| Command (in `backend`) | Purpose |
|---|---|
| `./mvnw -T 2 clean verify` | Compile and run all tests, independent modules in parallel (needs Docker running — tests use MySQL and Redis in containers). Keep `clean` after switching to another version: old build output would be picked up |
| `./mvnw -pl <service> -am spring-boot:run -Dspring-boot.run.profiles=dev` | Run one service against the Docker MySQL from `.env` |
| `./mvnw -pl <service> -am spring-boot:test-run` | Run one service against a throwaway MySQL, and Redis where it is used (no `.env` needed) |

`<service>` is `api-gateway`, `auth-service`, `project-service`, `task-service` or `notification-service`; `-am` builds the
shared modules first (`test-run` does not apply to the gateway, which has no database). Modules of the build (`backend/pom.xml`):

| Module | What it is | Port | Database |
|---|---|---|---|
| `taskflow-common` | Shared library: error format, JWT validation, `CurrentUser`, request IDs, paging, service-to-service calls, contracts between services, cache, outgoing events, jobs and locks, request limits, shared YAML defaults | – | – |
| `taskflow-test-support` | Test helpers: MySQL and Redis containers, test tokens, fake user directory, checks every service must pass | – | – |
| `api-gateway` | The only public entry point: routes `/api/**` to the services, cross-origin rules, request IDs, limits per address, the page about the API | 8080 | – |
| `auth-service` | Users, sign-in, tokens, profiles, user administration | 8081 | `taskflow_auth` |
| `project-service` | Projects, members, files, and who may see or manage a project | 8082 | `taskflow_project` |
| `task-service` | Tasks, comments, files, history, dependencies, recurring tasks, time tracking; dashboard, team, analytics and reports | 8083 | `taskflow_task` |
| `notification-service` | Notifications in the app and by email, live connections, preferences, due-soon and overdue notices, audit log, system status | 8084 | `taskflow_notification` |

Profiles: `dev` (local Docker MySQL, reads root `.env`), `prod` (addresses, databases and secrets from environment variables,
listed in each module's `application-prod.yml` and in the `taskflow-…-defaults.yml` files of `taskflow-common`; if one without a default is missing, the
process does not start). Tests use no profile; Testcontainers supplies the database.

Structure — each top-level package is a module; every service holds one, `task-service` two:

```
backend/taskflow-common/src/main/java/com/taskflow/
├── common/          error handling, correlation IDs, pagination, base entity, Clock,
│                    security/ (JWT validation, shared SecurityConfig + SecurityRules hook, CurrentUser, Role),
│                    internal/ (service tokens, /internal/** security, ServiceClient),
│                    cache/ (ProjectCache), files/ (uploaded files: storage, checks, endpoints),
│                    events/ (outgoing events: saved with the change, sent in the background), audit/ (what the audit log records),
│                    jobs/ (locks, runs), limit/ (requests per minute), redis/, status/, docs/ (description of the API)
├── auth/api/        UserDirectory: how other services look up users, and its HTTP client
├── project/api/     ProjectDirectory: project access checks and lookups, and its HTTP client
├── task/api/        TaskNotificationEvent; DueTaskQuery and TaskAssignments (unassign a removed member) with their HTTP clients
└── notification/api/ ProjectEventReceiver: the signal "this project has changed"; AccountEmails: codes and links; with their HTTP clients

backend/api-gateway/src/main/java/com/taskflow/
└── gateway/         route table (RouteConfig), path check, forwarded headers, CORS, limits per address, one log line per request,
                     503/504 for services that do not answer

backend/auth-service/src/main/java/com/taskflow/
├── config/          client for the notification service
└── auth/            users, login, token issuing (auth/security), sessions, two-factor sign-in, forgotten passwords, sign-in history,
                     rate limiting, user administration

backend/project-service/src/main/java/com/taskflow/
├── config/          clients for the auth, task and notification services
└── project/         projects, members, files, access rules (ProjectAccess), internal lookups for the other services

backend/task-service/src/main/java/com/taskflow/
├── config/          clients for the auth, project and notification services
├── task/            tasks, comments, files, history, dependencies, recurring tasks (with the job that creates them), time tracking,
│                    progress, events for the notification service; reads projects only via project.api
└── dashboard/       dashboard, team, analytics and reports; no tables, composed from project.api, task.api and auth.api

backend/notification-service/src/main/java/com/taskflow/
├── config/          clients for the auth, task and project services
├── notification/    turns events into notifications, due-soon and overdue notices, preferences, read/unread, live/ (WebSocket),
│                    email/ (queue, templates, sending)
├── audit/           the audit log: takes entries from all services, search for administrators
└── system/          asks all services how they are doing
```

Rules: a module never touches another module's entities or repositories; cross-module IDs are plain columns
(no cross-module foreign keys), and other modules read users only through `auth.api.UserDirectory`; each service's
schema is owned by its own Flyway migrations (`src/main/resources/db/migration`, file names prefixed with the module, e.g.
`V1__auth_create_users.sql`); controllers return DTOs, never entities.

Security: every endpoint requires a valid JWT unless listed as public in
[docs/API_CONTRACTS.md](docs/API_CONTRACTS.md). Controllers get the caller from a `CurrentUser` parameter
(built from the validated token — never from request data) and check resource access in the service layer.

### Demo mode (UI review without the backend)

```bash
cd frontend
npm run dev:demo            # http://localhost:5173
```

Sign in with `admin@demo.local`, `pm@demo.local` or `employee@demo.local` and password `Demo@12345`.
API calls are answered in the browser by [frontend/src/dev/demoAdapter.ts](frontend/src/dev/demoAdapter.ts) with
fictional sample data; a banner marks every page. Demo code is compiled out of production builds. The real APIs
now exist, so it is due for removal (pending approval).

Demo state (including users you add) lives in memory, so a full page reload signs you out of demo mode.
Demo mode covers the dashboard and user management only; Projects, Tasks and Notifications need the real backend.

## Frontend scripts

| Command | Purpose |
|---|---|
| `npm run dev` | Dev server on port 5173 (proxies `/api` to the gateway on `localhost:8080`) |
| `npm run dev:demo` | Dev server with demo data, no backend needed |
| `npm run build` | Type-check and production build |
| `npm run typecheck` | TypeScript only |
| `npm run lint` | oxlint |
| `npm test` | Vitest + React Testing Library (run once) |
| `npm run test:e2e` | The browser tests alone, against the system in `E2E_BASE_URL`; normally started by `run-e2e.ps1` (see [End-to-end tests](#end-to-end-tests)) |

## End-to-end tests

```bash
# From the repository root; takes about 6 minutes. After changing backend code, add -Build.
powershell -ExecutionPolicy Bypass -File infrastructure/scripts/run-e2e.ps1
```

This starts a complete, separate TaskFlow (temporary MySQL, Redis and mailbox, the gateway, the four services and the built web app) with an empty
database, made-up passwords and its own ports (11025, 13307, 15173, 16379, 18025, 18080–18084). It can run beside the normal development version
and never touches its data. It needs Docker, Google Chrome, `npm install` in `frontend`, and roughly 2.5 GB of free memory. Then it:

1. runs the browser tests in `frontend/e2e` (Playwright), one file after the other:
   - `workflow.spec.ts`: sign-in, accounts, projects, members, tasks, notifications, dashboard numbers, access by outsiders and
     by other roles, the cache, every screen, report download, sessions;
   - `task-features.spec.ts`: dragging cards on the board, dependencies, recurring tasks, time tracking, and who may do what there;
   - `collaboration.spec.ts`: comments with mentions, live updates, files, moving tasks between people, two people editing a project, and
     who may do what there;
   - `reports.spec.ts`: the dashboard widgets, the reports as Excel and PDF, whether both show the same figures, and who gets them;
   - `account-security.spec.ts`: two-factor sign-in and forgotten passwords with real emails, ending sessions, the sign-in history;
   - `operations.spec.ts`: emails that really arrive in a mailbox, the audit log, the system status, and the limit on sign-ins;
   - `without-redis.spec.ts`: one more after stopping Redis;
2. runs `check-database-isolation.ps1`, which proves that each service uses its own database only: tables, links between
   databases, account rights, really refused reads, and every statement MySQL recorded during the test;
3. checks that the cache was really used, and that the services logged no errors, passwords, keys or links for a new password.

Everything is removed afterwards. After a failure, the service logs are in `.run/e2e-logs`, and screenshots and traces in
`frontend/test-results`. If a run was interrupted hard, `run-e2e.ps1 -CleanUp` removes what it left.
`check-database-isolation.ps1` also works on the development database, with the `.env` in the repository root.

## Frontend structure

```
frontend/src/
├── api/          HTTP client, error normalisation, contract types, endpoint functions
├── components/   ui/ kit (Button, Card, Badge, DataTable, Dialog, form fields, states)
├── config/       app name, API base URL, validated chart colours
├── dev/          demo-mode adapter + fixtures (dev only, due for removal)
├── features/     one folder per screen: auth, dashboard, tasks, projects, …
├── hooks/        shared hooks
├── layouts/      app shell: sidebar, top bar
├── routes/       route table, guards, navigation config
├── test/         test setup and render helpers
├── utils/        formatting helpers
└── index.css     design: colours, panels, animations
```

## Local ports

| Component | Port |
|---|---|
| Frontend (Vite) | 5173 |
| API gateway | 8080 |
| Auth / Project / Task / Notification service | 8081 / 8082 / 8083 / 8084 |
| MySQL (Docker) | **3307** (3306 is taken by a local MySQL) |
| Redis (Docker) | 6379 |
| Test mailbox (Docker, only when started) | 8025 (page), 1025 (SMTP) |
