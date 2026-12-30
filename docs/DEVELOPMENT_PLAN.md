# TaskFlow — Development Plan

Source of truth: [SRS_v1.0.pdf](SRS_v1.0.pdf) and [CLAUDE.md](../CLAUDE.md). How to run it: [README.md](../README.md).
This plan turns those into an ordered, verifiable build sequence. Each phase must meet its exit
criteria before the next one starts.

**Approved decisions (2026-12-17):** modular monolith first, extract in Phase 8 · Docker MySQL on host port 3307 ·
Phase 0 + Phase 1 approved to start.

**Phase status:** 0 ✅ · 1 ✅ · 2 ✅ · 3 ✅ (2026-12-17) · 4 ✅ (2026-12-18) · 5 ✅ (2026-12-18) · 6 ✅ (2026-12-18) · 7 ✅ (2026-12-18) · 8 ✅ (2026-12-29) · 9 ✅ (2026-12-29) · 10 🔶 (Docker done 2026-12-29, Ngrok test open) · 11 🔶 (written and rehearsed 2026-12-30, first run on GitHub open) · 12 🔶 (written and rehearsed 2026-12-30, real server open).

**After these phases:** 25 advanced features in seven further phases, A1 to A7, planned and tracked in
[ADVANCED_FEATURES_PLAN.md](ADVANCED_FEATURES_PLAN.md).

The notes below were written per phase, newest first; where a later phase changed something, the older note says so.

Design refresh (2026-12-30) — at the user's request the whole web app, sign-in page included, follows a new reference picture:
black, white and grey, rounded panels on a plain light grey. The picture's wavy, glass-like background was built first and then
removed at the user's request. It replaces the blue design of CLAUDE.md §7. Only looks changed: no text, route, API call or
permission.

- One place for colours: the tokens in `frontend/src/index.css`. A `Card` has a `tone`: `white` or `dark`. A dark card
  re-defines the colour names, so its content needs no styles of its own. Do not put `StatusBadge` or `PriorityBadge` on a dark
  card: their dots are dark greys.
- Colour is kept for meaning: red for errors, overdue and blocked, amber for high load and on hold, green for done.
- Charts use shades of grey in the order of the data (`frontend/src/config/chartColors.ts`). The lightest shades are weak on white,
  so the names and values next to every chart must stay.
- Animation is CSS only, no new package: panels rise in, charts draw themselves. A device set to "reduce
  motion" gets none of it.
- Nothing moves forever, except the loading circle. The first version had a slowly drifting background. That cost 10 % of a processor
  core per open window, and on the 12 GB laptop it slowed the services so much that the end-to-end tests failed. For the same reason
  there is no `backdrop-filter`.

Phase 12 exit criteria — "application is deployed, smoke-tested and recoverable". Rehearsed on a simulated server: an empty Ubuntu
24.04 with its own systemd, firewall and Docker, reached from other machines by its name, and a test certificate authority.

| Scope item | Evidence |
|---|---|
| Server setup | `server-setup.sh`: empty server ready after 60 s. A second run changes no password; a run that stopped half-way continues |
| HTTPS | `nginx/taskflow.conf`: only TLS 1.2 and 1.3, plain HTTP moves to HTTPS, other names get no answer, a renewed certificate is used by itself |
| Firewall, databases not reachable | From another machine only ports 22, 80 and 443 answer, also after a restart. MySQL and Redis have no published port any more |
| Secrets | Made on the server, readable for the deployment user only; none in the logs of the containers or Nginx |
| End-to-end regression over HTTPS | All 19 browser tests of `workflow.spec.ts`, and `without-redis.spec.ts` |
| Sign-in limit | One visitor is stopped after 20 wrong tries despite made-up `X-Forwarded-For`; another one can still sign in |
| Known weaknesses in libraries | The scan found 106 serious ones with a fix in the web image and more in the others, all in the base systems, none in our Java or npm libraries. After changing to a current, smaller Nginx image and adding the base systems' updates to every build: none with a fix in all six images. `security.yml` repeats the scan every week. The MySQL and Redis images were not scanned |
| Deployment and going back | First deployment 143 s; update 127 s with the data kept; a crashing version was undone after 88 s |
| Backup and restore | Data destroyed on purpose, then restored: every table identical, 66 s. Damaged or unrelated files change nothing |
| Loss of the server | New server, other passwords, only the backup file moved over: every table identical, people sign in with their own passwords |
| Monitoring | A stopped service, a silent server and an invalid certificate were noticed. After a restart of the server all was healthy in 89 s |
| A real server | **Open.** It needs a server and an address ([one-time setup](DEPLOYMENT.md#one-time-setup)) |

Phase 12 notes:
- Nginx runs on the server itself, not in a container: it keeps the certificate, and shows a page saying "being updated" while the
  containers are replaced.
- Nginx passes `/api/` to the gateway directly. Through the web app's container every visitor would have had the same address, and
  the sign-in limit would have locked out everybody together.
- A backup is one consistent file of all four databases, made with MySQL's own tools. It contains no database accounts, so it
  fits a server with other passwords. It is not encrypted and stays on the server; copying it elsewhere is up to the administrator.
- The images take in the newest security updates of their base system when they are built, so a new release is all it takes to get them.
- `/status.txt` says "ok" or "problem" and nothing else, so the Monitor workflow needs no access to the server.
- Not included: a second server for updates without interruption, and backups between the nightly ones.

Phase 11 exit criteria — "a pull request runs checks and a successful approved release can be deployed":

| Scope item | Evidence |
|---|---|
| Checks for pull requests | `ci.yml` with three jobs. Their commands were run on the development laptop: backend and frontend in Linux containers (354 and 173 tests passed), the whole system with `ci-stack.sh` (all browser tests, database isolation, logs) |
| Versioned images, only after the checks | `release.yml`. Saving, loading and pushing the tested images was tried with a private registry that needs a password |
| Protected deployment with health check | `deploy.yml`, `deploy.sh`. Rehearsed with the workflow's own commands, over SSH, on a stand-in server: a first deployment, and an update in about 3 minutes with the data kept |
| Going back | A version that keeps crashing was refused after 25 s, and the version before it was running again after 160 s, without anybody doing anything. By hand on the server: tried too. How to: [DEPLOYMENT.md](DEPLOYMENT.md) |
| Refused | Input that is not a version, a commit that does not exist, a version that was never published, and a server with another identity |
| A real run on GitHub | **Open.** It needs a push, the branch rule, the environment `production` and a server ([one-time setup](DEPLOYMENT.md#one-time-setup)) |

Phase 11 notes:
- What is published is what was tested: the images go from the checks to the registry as a file and are not built again.
- A version is the run number and the commit. It never changes, and the server gets its Compose file and scripts from the same commit.
- Every action is pinned to a commit, and each job has only the rights it needs. The secrets for the server belong to the environment
  `production`, so only an approved deployment can read them; pull requests never can.
- The repository is public, and so is the output of its workflows. That is why a deployment prints the state of the containers, but
  not their logs.
- An update means a few minutes without service, because the services start again on the same server. Avoiding that needs a second
  copy of each service, which is not planned for the MVP.
- `docker compose up --wait` does not notice a container that keeps crashing, because Docker starts it again each time; the first
  rehearsal waited the full 10 minutes. `deploy.sh` counts the restarts instead.
- The first run on Linux found six frontend tests that only passed on a computer set to Indian English. The app shows dates in each
  user's language, and that stays; the tests now use one fixed language.
- The health checks allow 6 minutes for a start. On a slow computer the services needed more than the 4 minutes they had.

Phase 10 exit criteria — "documented Docker startup works; external test succeeds without exposing databases":

| Scope item | Evidence |
|---|---|
| Dockerfiles | `backend/Dockerfile` (one for the gateway and the four services), `frontend/Dockerfile`; fixed versions, ordinary users, read-only file system, no secrets in the images |
| Compose with health checks, networks, volumes | `docker compose … up -d --build --wait` from nothing: all healthy after 110 s on the development laptop. Data survived an update and a new MySQL container |
| The workflow in containers | All 19 browser tests of `workflow.spec.ts` against the containers, and `without-redis.spec.ts` with Redis stopped |
| Databases not exposed | The web app and the gateway cannot reach MySQL or Redis; every published port is bound to 127.0.0.1; at the gateway `/internal` answers 404, and so does `/actuator` except for the plain health status |
| Outages | After a MySQL restart sign-in worked again within 4 s; `503` while auth-service is down, `502` while the gateway is down, then normal again by itself |
| External test through Ngrok | **Open.** The free plan has one public address, and the demo is using it. Without Ngrok it was checked that a caller cannot dodge the sign-in limit with a made-up `X-Forwarded-For` |

Memory at its peak, with 20 requests at a time for 25 s: services 283 to 357 MiB each (limit 512), gateway 181 (limit 320), MySQL about 505.

Phase 10 notes:
- The containers run the `prod` profile, so what is tested here is what will be deployed; only HTTPS is missing. Its session cookie
  is `Secure`, which Chrome accepts on `http://localhost` (tested there only).
- The browser uses one address: Nginx in the web image serves the app and passes `/api` to the gateway. It also sets a strict
  content security policy. The gateway has a port of its own only for API tests and Ngrok.
- Four networks: `data` (MySQL, Redis, services) and `services` (gateway, services) have no way out; `web` joins the web app and the
  gateway; `local` exists only so that MySQL and Redis can publish their port for development.
- `db-setup` creates the databases and accounts at every `up`, with the same script as `provision-service-databases.ps1`. MySQL's own
  init folder was not used, because it runs only for a new volume. It refuses to start beside data that was not moved yet.
- The images are built without running the tests, because the tests start containers themselves. CI runs them in a job of their own.
- After this change, the first `up` replaces the MySQL container, because it joins new networks. Its data is in the volume and stays.

Phase 9 exit criteria — "cache hit/miss and invalidation behavior are demonstrated and verified":

| Scope item | Evidence |
|---|---|
| Redis configuration | `redis` in `docker-compose.yml` (this computer only, 64 MB, nothing on disk); `taskflow-cache-defaults.yml`; production does not start without `REDIS_HOST` and `REDIS_PASSWORD` |
| Hit and miss | `ProjectCacheTest`, `CacheIntegrationTest`, `ProjectCacheIntegrationTest`; `run-e2e.ps1` fails if no dashboard came from the cache |
| Invalidation | One test per kind of change (task, comment, member, project), rolled back changes, changes in the middle of a read; scenario 11 in the browser |
| Stale data | Unreported changes show when the copy expires; lifetimes above 5 minutes are refused |
| Without Redis | `RedisUnavailableTest`, a Redis that hangs, and a browser test after stopping it |

Measured through the gateway on a laptop with 60 projects, 12,000 tasks and 61 users: one request at a time, median of 30, in ms.
Answers were the same with and without Redis.

| Request | Without Redis | From the cache | Computed and stored |
|---|---:|---:|---:|
| Dashboard, administrator | 219 | 18 | 248 |
| Dashboard, project manager | 155 | 16–18 | 170 |
| Dashboard, employee | 119 | 15–16 | – |
| Task counts of 20 projects | 33 | 23–25 | 32 |
| One project | 26 | 15–17 | 30 |
| 20 projects | 32 | 20–22 | 35 |

So the dashboard gains most (7 to 12 times as fast), the project figures about 10 ms. When a figure has to be computed anyway,
the dashboard takes roughly a tenth longer than without Redis. Behavior under many users at once was not measured.

Phase 9 notes:
- **One mark per project instead of deleting keys.** A change to a project affects the dashboards of all its members and of every
  administrator, and only project-service knows who they are. So nobody looks for keys to delete: the change replaces the
  project's mark, and every copy made under the old mark stops counting. It also works between services: project-service
  marks a membership change, and the dashboard in task-service follows. How it works: README, "Cache".
- Spring's `@Cacheable` was not used: it stores a value even if somebody saved while it was being computed, and it would need the
  list of affected users for every change.
- The two services share the Redis keys `project:{id}:changed`; that is the contract between them, in `taskflow-common`. Neither
  reads the other's copies.
- `ProjectService.get` and `search` run READ_COMMITTED. With MySQL's default they could count members in an older snapshot and
  store that under the newest mark.
- The project cache holds only the owner's name and the member count. Name, dates, status and the caller's rights come from MySQL
  every time.
- Not built: `user:{userId}:summary` from SRS §10. It would keep email addresses in Redis for a lookup by primary key.
- Login limits stay in the memory of auth-service; Redis is needed for them once it runs on more than one instance.
- The throwaway database of `run-e2e.ps1` no longer waits for the disk on every save. One run had failed because creating a task
  took over 10 seconds; the next one recorded disk waits of up to 6.9 seconds in Docker Desktop. That is the likely cause.

Phase 8 exit criteria — "services start independently and the end-to-end workflow works through the Gateway":

| Scope item | Evidence |
|---|---|
| Service ownership and API contracts confirmed | README (Architecture) and [API_CONTRACTS.md](API_CONTRACTS.md); every endpoint in the code is documented and the other way round, and each public one is routed to the service that has it |
| Gateway routing | `RouteConfig`; `ApiGatewayTest` (routes, refused paths, headers, CORS, timeouts) |
| Independently runnable services | Each service and the gateway started alone and reported healthy; only requests that need a missing service got `503` |
| Service calls with timeouts and error handling | `ServiceClient` and its tests; outages of single services tried by hand and in the browser test |
| No service reads another's database | `check-database-isolation.ps1 -Strict`, part of every `run-e2e.ps1` run |
| Workflow through the gateway | `frontend/e2e/workflow.spec.ts`: CLAUDE.md §14 scenarios 1–10 |

Still open from Phase 8:
- The existing development data is still in `taskflow_db` and has to be moved once (README, "Moving existing data").
- `backend/taskflow-app` (build output of the former single application, not in Git) stays until its removal is approved.
- Demo mode (`frontend/src/dev`, `npm run dev:demo`) and three unused files (`components/UpcomingFeature.tsx`,
  `features/dashboard/LazyDashboardPage.tsx`, `features/tasks/LazyTaskPages.tsx`) are due for removal, pending approval.

Phase 8 notes:
- Built in ten steps: multi-module build, service-to-service calls, auth-, notification-, project- and task-service, gateway,
  data copy and start scripts, end-to-end checks, documentation.
- `auth-service` (8081) owns users and refresh tokens in `taskflow_auth`, with its own Flyway history (V1, V2, V6). It is the
  only service that issues access tokens; the others only validate them.
- The other modules look users up through `HttpUserDirectory` → `POST /internal/users/lookup`. If auth is down, requests
  that need user names or an active check fail with 503 and roll back; they never treat a user as missing.
- Contracts between services live in `taskflow-common` and keep their package (`com.taskflow.auth.api`). The real client
  is tested against the real endpoint in auth-service (`InternalUserLookupTest`); other services test with a fake.
- `notification-service` (8084) owns notifications and mutes in `taskflow_notification` (V5, V7). task-service sends it each
  task event after commit through `TaskEventSender`: one background thread (order kept), at most 500 queued events, 10 s
  to drain on shutdown. Best effort by design: if the service is down or the app is killed, those notifications are lost
  and logged. An outbox table or a broker would remove that gap; not needed for the MVP.
- Due-soon reminders ask task-service for due tasks (`GET /internal/tasks/due`), which leaves out archived projects itself,
  so notification-service never needs the project service. A run that fails is repeated by the next one (every 15 min).
- `project-service` (8082) owns projects and members in `taskflow_project` (V3) and is the only place that decides who may see or
  manage a project. task-service asks it on every request (`/internal/projects/**`); access is never cached, so a
  removed member loses access at once. If it is down those requests fail with 503; access is never assumed.
- Removing a member spans two services: project-service first asks task-service to unassign the person's unfinished tasks
  (`POST /internal/tasks/unassign`, repeatable), then deletes the membership. Any failure leaves a state that repeating the
  request completes. As before, a task assigned to that person in the same instant can slip through.
- `task-service` (8083) owns tasks, comments and history in `taskflow_task` (V4). The `dashboard` module (dashboard, team,
  analytics, reports) runs in the same service, because nearly all its figures are task data; it still owns no tables and
  reads tasks only through `task.api`, so it can move out later.
- Every service starts and reports healthy whether or not the others are running; only requests that need a missing
  service fail (503).
- `api-gateway` (8080) uses Spring Cloud Gateway 5.1 (release train 2026.0, built for Spring Boot 4.2) in its servlet variant, so
  it shares the request-ID filter and the error format with the services. Routes are an explicit list in `RouteConfig`;
  everything else, `/internal/**` included, is 404. It has no secrets and no database, and the services keep checking tokens
  themselves, so a mistake in the gateway cannot open an endpoint.
- The gateway drops `X-Forwarded-*` from clients and sends services one address, the one it saw. The library's own filter was not
  used: behind a trusted proxy it removes the real client address, which the sign-in rate limit needs.
- CORS moved from the services to the gateway. A request is never repeated by the gateway: 503 means it was not delivered,
  504 that it was, so a change may have been saved.
- `ProjectDirectoryContract` (test support) holds the rules other services rely on. It runs against the real service and against
  the in-memory fake that the task and dashboard tests use, so the two cannot drift apart.
- `copy-data-to-service-databases.ps1` moves the Phase 7 data: it recreates each service's tables from `taskflow_db` with their
  rows, and copies the matching part of the Flyway history (V1/V2/V6, V3, V4, V5/V7), so the services carry on from there. It
  must run before the first start, because auth-service creates an administrator in an empty database; the start script checks.
  Rehearsed with a Phase 7 instance: the API gave the same answers before and after the move.
- `start-backend.ps1` / `stop-backend.ps1` run the five processes locally with fixed memory limits (4 × 192 MB and 128 MB heap).
  Stopping ends the processes at once, without the graceful shutdown a container gets; harmless locally.
- `run-e2e.ps1` runs the CLAUDE.md §14 scenarios 1–10 in a real browser (Playwright, `frontend/e2e`) against a temporary
  system of its own, built with the same scripts as the development one (`-InstanceDir`). Scenario 11 (cache invalidation)
  was added in Phase 9. The tests only need `E2E_BASE_URL` and an administrator, so CI can run them later against
  a Docker Compose stack.
- `check-database-isolation.ps1` is the proof for "no service accesses another service's database": besides the rights of the
  accounts it searches the statements MySQL recorded per database for names that belong to another service.
- Found on the way: the web app ended a valid session whenever it could not be renewed, also when `auth-service` was only
  unreachable for a moment. Now only a refusal ends it; a temporary failure (no answer, 429, 5xx) is shown as an error, and on
  page load with "Try again".
- Comparing the contract with the running gateway showed that `/actuator` and `/actuator/info` answered without a token (no
  data in them). Now only health is exposed, by the gateway and by every service, and the tests cover it.
- `CORS_ALLOWED_ORIGINS` is checked at the start: without it in production, or with a value that no browser sends (a path, a
  trailing `/`, `*`), the gateway used to start and then refuse the web app; now it stops with a message.
- Versions between steps 3 and 7 have no gateway, so the web UI does not run with them.

Phase 7 notes:
- Every navigation screen now works on live data: Analytics, Calendar, Team Members, Reports, Notifications,
  Profile, Settings and Help. The Phase 1 placeholder component `UpcomingFeature` is no longer used.
- Team, Analytics and Reports live in the `dashboard` module, which still owns no tables: it composes
  `ProjectDirectory` (new: `memberships`, project status and dates in `ProjectInfo`), `TaskStatistics` (new:
  open load per assignee, counts per project, created/completed times, tasks open during a period) and
  `UserDirectory`. Since Phase 8 these interfaces are service clients.
- Scope is the dashboard's everywhere: ADMIN sees every live project, everyone else the live projects they
  belong to; a `projectId` outside that scope is 404. Reports are ADMIN/PM only, guarded by the URL rule,
  `@PreAuthorize` and the service.
- Periods are calendar dates in the viewer's time zone (max 366 days; daily points up to 92 days, then weekly).
  "Completed" uses each task's current `completedAt` (set while a task is DONE): a reopened task stops
  counting, and one finished again counts once, at its last completion. History-based counts can come later.
- CSV exports neutralise spreadsheet formulas (leading `= + - @`, tab, CR get a `'`), use RFC 4180 quoting
  and a UTF-8 BOM, and are capped at 10,000 task rows. Downloads go through the API client (Bearer token),
  so `Content-Disposition` is now exposed to CORS clients; a failed download shows the server's message.
- Profile: users edit their own name and job title (`PATCH /api/auth/me`) and change their password
  (`POST /api/auth/me/password`), which revokes every other session (`PASSWORD_CHANGED`, V6) and counts wrong
  current passwords against the sign-in rate limit. `ApiException.withFieldError` lets a business-rule 400
  name its field, so forms no longer match on message text.
- Settings: per-user notification preferences (V7 `notification_mutes`; assignment notifications are always
  on) and a device-only "week starts on" choice for the calendar (localStorage, not sent to the server).
- Calendar: month/week/day views over `GET /api/tasks` with `dueFrom`/`dueTo` (one page of 100; a notice says
  when there are more).
- Every chart has a text or table twin. (The chart colours of this phase were replaced; see "Design refresh".)
- Analytics, Team and Reports are code-split; their queries sit under the dashboard query key, so task and
  project writes refresh them. Main bundle 476 kB (Recharts loads only with chart pages).
- Fixed on the way: Team paging computed the offset in `int`, so a huge `page` returned 500 (now `long`).
  The browser walkthrough found the calendar month grid widening the whole page on phones (hidden labels
  escaped its scroll area; fixed with `relative`), and notification checkboxes that only flipped after the
  server answered (now optimistic, rolled back on error, re-read after the last save).
- The dev-only demo adapter (`npm run dev:demo`) answers 501 for every endpoint added since Phase 3.

Phase 6 notes:
- SRS mapping: dashboard = FR-07, notifications = FR-08. Code comments from Phase 5 cited shifted FR numbers;
  corrected to FR-05 (tasks), FR-06 (status, comments), FR-09 (filters).
- New read-only contracts so modules stay separable for Phase 8: `task.api.TaskStatistics` (counts, activity
  times, tasks due soon) and `ProjectDirectory.visibleLiveProjects` / `memberUserIds`. The dashboard module
  only composes them with `auth.api.UserDirectory`; it has no tables of its own.
- Metric definitions are in API_CONTRACTS (Dashboard). Utilization = active team members with ≥ 1 open task ÷
  active team members — a simple, explainable proxy; there is no effort/capacity data to do better.
- The browser sends its IANA time zone (`tz`); "today", at-risk end dates and the activity heatmap use it.
- The task module publishes `TaskNotificationEvent`; the notification module handles it after commit
  (`@TransactionalEventListener(AFTER_COMMIT)` + `REQUIRES_NEW`), so a rolled-back change never notifies and
  a notification failure never undoes a task change. Since Phase 8 the event is an internal call, sent in the background.
- Due-soon reminders: a scheduler (every 15 min, `taskflow.notifications.due-soon.*`, off in tests) notifies
  the assignee once per task and due time (unique `dedupe_key`, safe with several app instances). Tasks in
  archived projects and deactivated assignees are skipped.
- The header badge polls the unread count every 60 s while the tab is visible (no WebSocket/SSE in the MVP).
- Task and project writes invalidate the cached dashboard query in the browser.
- Projects, project detail, users and notifications pages are now code-split with one `lazyPage` helper;
  the main bundle dropped from 505 kB to 449 kB.

Phase 5 notes:
- Task module (`com.taskflow.task`) reads projects only through `project.api.ProjectDirectory`, which wraps
  `ProjectAccess`, so tasks follow exactly the project rules (non-members 404, non-managers 403, archived 409).
  The assignee may change a task's status; only the project's managers create, edit, assign and delete.
- Removing a project member publishes `ProjectMemberRemovedEvent`; the task module unassigns that user's
  unfinished tasks in the same transaction and records it in history (DONE tasks keep their assignee). Since
  Phase 8 this is an internal call made before the member is removed. Deactivating a user does **not** unassign
  their tasks; the workload views list deactivated people as long as they hold unfinished tasks.
- Due dates: the UI picks a day and stores the end of that day in the user's timezone as a UTC instant.
- `status_rank` / `priority_rank` columns give workflow/severity sort order; tasks without a due date sort last.
- `task_history` records every field change (it will feed the Phase 6 team-activity heatmap). Comments cannot
  be edited or deleted yet.
- The task list is limited to live projects (or one explicitly chosen project). Visible project IDs are
  passed into the task query (since Phase 8 from project-service); revisit if an organisation has thousands of projects.
- Board view loads one page of 100 tasks and says so when there are more (no drag-and-drop; the status
  select is keyboard accessible).
- Frontend `asyncUtilTimeout` raised to 5 s (navigation tests on a saturated machine); assertions unchanged.
  Task pages are code-split; the main bundle is just under Vite's 500 kB warning (498 kB).

Phase 4 notes:
- Project statuses are not listed in the SRS; chosen: `PLANNING`, `ACTIVE`, `ON_HOLD`, `COMPLETED`.
  Archive is separate (soft delete via `deleted_at`) and makes a project read-only until restored.
- Access lives in one class, `project.service.ProjectAccess`: non-members get **404** (no existence leak),
  members without manage rights get **403**. Manage = ADMIN, or PROJECT_MANAGER with project role
  OWNER/MANAGER. Phase 5 task endpoints must reuse it (expose it via a `project.api` interface then).
- The project module reads users only through the new `auth.api.UserDirectory` interface (since Phase 8 a
  REST client). `GET /api/directory/users` is the people picker for ADMIN/PM.
- Shared `common.web.PageQuery` now does paging bounds, sort whitelisting and LIKE escaping for every list.
  Fixed on the way: admin user search now also matches job title, as the UI and contract said.
- Progress per project needs tasks; it is added in Phase 5 rather than shown as an invented number.
- When a member is removed, their tasks in that project must be handled in Phase 5 (reassign or block).
- Frontend test timeout raised to 15 s: whole-app route renders exceeded 5 s on a saturated 4-core machine
  (assertions unchanged).

Phase 3 notes:
- Spring Security resource server with HS256 JWTs (15 min) signed by `JWT_SECRET` (≥ 32 bytes, startup fails
  otherwise). The decoder checks signature, expiry, issuer, audience and that `role` is a known role.
- Refresh tokens: random, SHA-256 hashed in `refresh_tokens`, one family per sign-in, rotated on every use,
  reuse after a 30 s grace window revokes the family. Cookie: HttpOnly, SameSite=Strict, Path=/api/auth,
  Secure except in the `dev` profile. SameSite=Strict plus the narrow path is the CSRF defence for the
  cookie endpoints; every other endpoint uses a Bearer header, so CSRF protection is disabled.
- Default-deny: anonymous requests to *any* non-public path get 401 (even unknown paths, which return 404
  once authenticated).
- Login rate limiting is **in memory, per instance** (5 failures/email, 20/IP per 15 min). Move it to Redis
  when auth runs on more than one instance.
- Role changes and deactivation revoke refresh tokens at once, but an access token already issued remains
  valid until it expires (≤ 15 min). `/api/auth/me` and refresh check `active` on every call. If immediate
  revocation is needed later, add a per-request active check or a short token deny-list in Redis.
- The client IP used for rate limiting comes from the gateway (since Phase 8). The gateway itself believes
  `X-Forwarded-For` only in the `prod` profile (`server.forward-headers-strategy: native`), where it must be
  reachable through Nginx only; Nginx must overwrite, not append, that header.
- First administrator comes from `BOOTSTRAP_ADMIN_*` and is created only while the users table is empty.
- Known UI limitation: on phones, wide tables (users, workload) scroll horizontally inside their card.

Phase 2 notes:
- Spring Boot **4.2.1** (approved instead of 3.x, which is end-of-life), Java 17, Maven Wrapper 3.10.2.
- MySQL `8.4.13` pinned in both `infrastructure/docker-compose.yml` and the Testcontainers config.
- The first persisted entity is `users` (auth module); its endpoints arrived with security in Phase 3.
- MySQL check-constraint violations (error 3819) are not translated to `DataIntegrityViolationException` by
  Spring's JDBC translator. JPA code cannot produce them for enums; revisit if a check constraint guards
  free-form input.

Phase 1 notes:
- The frontend scaffold uses **oxlint** (create-vite default) instead of ESLint, and TypeScript 7.
- Screens without an API yet show what they will contain and the phase that delivers them; no invented data.
- The dashboard widgets are built against the `GET /api/dashboard/summary` contract
  ([API_CONTRACTS.md](API_CONTRACTS.md)). Sample data comes only from the dev-only demo adapter (`npm run dev:demo`).
- Access tokens live in memory; since Phase 3 a reload restores the session through the refresh cookie.

---

## 1. Discovery report (2026-12-17)

| Item | Finding | Impact |
|---|---|---|
| Repository | Empty folder, not a git repo | New project; standard structure from CLAUDE.md §17 |
| Java | 17.0.12 (Oracle) | Acceptable per CLAUDE.md; target `release 17`, upgrade to 21 later is a one-line change |
| Maven / Gradle | Not installed | Use the **Maven Wrapper** (`mvnw`), no global install needed |
| Node / npm | v22.19.0 / 11.12.1 | Fine for Vite + React + TypeScript |
| Docker | 28.5.1 + Compose v2.40.3 installed, **Docker Desktop not running** | Must be started for Redis, Testcontainers and Phase 10 |
| MySQL | Local `MYSQL80` service **running on 3306** | Docker MySQL must use host port **3307**, or we use the local server |
| Redis | Not installed | Run via Docker (needed from Phase 9) |
| ngrok | Not installed | Needed only in Phase 10 |

---

## 2. Technical decisions

| Area | Decision | Reason |
|---|---|---|
| Frontend language | TypeScript | CLAUDE.md: prefer TS for a new project |
| Frontend stack | React + Vite + React Router + Axios | SRS §5 |
| Server state | TanStack Query | Gives consistent loading / error / empty states for every screen |
| Styling | Tailwind CSS (one approach only) | Fast to match the light, rounded TaskFlow reference |
| Charts | Recharts | Donut (priority), bars (status), heatmap-style grid (activity) |
| Frontend tests | Vitest + React Testing Library | SRS §13 |
| Backend | Spring Boot 4.2.x, Java 17, Maven Wrapper | SRS §5 asks for 3.x; 3.x is end-of-life since 2026-06-30, so 4.2 was approved |
| Auth | Spring Security + JWT (HS256) via `spring-boot-starter-oauth2-resource-server` | Built-in JWT validation, no extra JWT library |
| Passwords | BCrypt | SRS §9 |
| Persistence | Spring Data JPA + **Flyway** migrations | CLAUDE.md §9: no Hibernate auto-update |
| IDs | `BIGINT` auto-increment everywhere | Appendix B: pick one, use it consistently |
| Time | `Instant` / UTC in DB and API (ISO-8601 `Z`); local time in UI | SRS §2 |
| Errors | One JSON shape: `timestamp, status, error, message, path` (+ `fieldErrors`) | SRS §8 |
| Pagination | `page, size, sort` → `content, totalElements, totalPages` | Appendix B |
| Backend tests | JUnit 5, Mockito, MockMvc, Testcontainers (MySQL, Redis) | SRS §13 |
| Cache | Redis 8 through `StringRedisTemplate` and one own class, `ProjectCache` | SRS §10; why not Spring's `@Cacheable`: Phase 9 notes |

### Architecture approach — modular monolith first, then extract

As SRS §5 ("Microservices scope warning") and CLAUDE.md §6 recommend, Phases 2–7 build **one Spring Boot
application** with strict module boundaries. Phase 8 then extracted each module into its own service.

```
com.taskflow
├── common/        error handling, pagination, security utilities  → taskflow-common (library)
├── auth/          users, login, JWT           → auth-service (8081)
├── project/       projects, members           → project-service (8082)
├── task/          tasks, comments, history    → task-service (8083)
├── dashboard/     read-only aggregation       → task-service (8083)
└── notification/  notifications               → notification-service (8084)
```

Boundary rules that made the extraction cheap and still apply:
- Each module owns its tables (prefixed migrations); **no JPA relations or repository calls across modules**.
- Modules talk only through a small public interface (e.g. `project.api.ProjectDirectory`).
  Since Phase 8 those interfaces have REST-client implementations with timeouts.
- Cross-module IDs (`owner_user_id`, `assignee_user_id`, `project_id` in tasks) are plain columns, never foreign keys.

---

## 3. Repository structure (target)

```
Smart Task Management System/
├── frontend/                 React + Vite + TS; browser tests in e2e/
├── backend/
│   ├── taskflow-common/      shared library
│   ├── taskflow-test-support/ shared test helpers
│   ├── api-gateway/
│   ├── auth-service/
│   ├── project-service/
│   ├── task-service/
│   └── notification-service/
├── infrastructure/
│   ├── docker-compose.yml
│   ├── mysql/                creates the services' databases and accounts
│   ├── docker-compose.prod.yml   what is different on the production server
│   ├── nginx/                HTTPS on the production server
│   └── scripts/              databases, data copy, start/stop, end-to-end tests, CI; server setup, deployment, backup, checks
├── .github/workflows/        checks, releases, deployment (docs/DEPLOYMENT.md)
├── docs/
├── .env.example
├── .gitignore
├── README.md
└── CLAUDE.md
```

---

## 4. Phased roadmap

| # | Phase | Deliverables | Exit criteria (verified by) |
|---|---|---|---|
| 0 | Discovery & plan | This document, git repo, `.gitignore`, `.env.example`, README skeleton | Plan approved; `git status` clean after first commit |
| 1 | Frontend foundation | Vite app, Tailwind theme, app shell (sidebar, top bar, responsive mobile nav), all routes, shared UI kit (Button, Card, Badge, Table, Dialog, FormField, EmptyState, ErrorState, Spinner), Login page UI | `npm run build`, `npm run lint`, `npm test` pass; all routes render with no console errors at desktop / tablet / mobile widths |
| 2 | Backend foundation | Spring Boot app, profiles (`dev`, `test`, `prod`), MySQL + Flyway, global exception handler, `/actuator/health`, test baseline | `./mvnw verify` passes; app starts against MySQL; health endpoint returns `UP` |
| 3 | Authentication & authorization | `users` table, BCrypt, `POST /api/auth/login`, `GET /api/auth/me`, JWT issue/validate, role checks, admin user CRUD (FR-01, FR-02); React login, token handling, protected routes | Tests: valid login → 200 + token, invalid → 401, no token → 401, wrong role → 403; browser login works |
| 4 | Projects & membership | Project CRUD + archive (soft delete), members add/remove, permission + membership checks, pagination (FR-03, FR-04); Projects list + detail UI | Tests: PM creates project, adds member; employee cannot create (403); non-member cannot view (403/404) |
| 5 | Tasks & workflow | Task CRUD, assignment (assignee must be a project member), priority, due date, `PATCH …/status`, filters/sort/pagination, comments, status history (FR-05, FR-06, FR-09); Tasks list + board + detail UI, My Tasks | Tests: invalid status/priority → 400, task in inaccessible project → 403/404; full create → assign → status flow works in the browser |
| 6 | Dashboard & notifications | `GET /api/dashboard/summary` (KPI cards, status distribution, priority distribution, team activity, team workload), notifications on assignment / status change, unread + mark-as-read (FR-07, FR-08); dashboard matching the reference design with live data | Dashboard numbers match seeded DB rows in tests; assignment creates a notification; mark-read works |
| 7 | Remaining screens | Analytics, Calendar (day/week/month), Team Members, Reports (date range + CSV export, access-scoped), Profile & Settings (edit profile, change password), Help & Support, audit history (FR-11) | Each screen loads real data and has loading/empty/error states; report export respects permissions (tested) |
| 8 | Microservices & gateway | Spring Cloud Gateway (8080), extract auth/project/task/notification services (8081–8084), separate DBs (`taskflow_auth`, `taskflow_project`, `taskflow_task`, `taskflow_notification`), internal REST clients with timeouts and bounded retries | Each service starts on its own; full end-to-end workflow passes through the gateway; no service reads another's database |
| 9 | Redis caching | Cache-aside for `dashboard:user:{id}` (30–60 s), `project:{id}` (2–5 min), `project:{id}:task-summary` (30–60 s); eviction after commit; MySQL fallback if Redis is down (FR-10) | Tests for cache hit, miss, invalidation after task update, and Redis-down fallback |
| 10 | Docker & ngrok | Multi-stage Dockerfiles (non-root, pinned tags), full Compose stack with health checks, internal network, named volumes; ngrok exposes **only** the gateway | `docker compose up -d` from a clean state → all healthy; external call through the ngrok URL succeeds; MySQL/Redis not reachable externally |
| 11 | CI/CD | GitHub Actions: backend build+test, frontend lint+test+build, image build/push, protected deploy workflow with health check | Failing test fails the PR; successful main build publishes versioned images |
| 12 | Production readiness | Nginx + HTTPS, firewall, secrets, backups, rollback procedure, final README / deployment guide | Deployed, smoke-tested, rollback rehearsed |

### Vertical-slice priority
The SRS asks for a working slice first: **login → create project → create task → assign task → update status**.
Phases 1–5 deliver exactly that slice; everything after builds on a working app.

---

## 5. Commands

The README explains each of them. Scripts run from the repository root with `powershell -ExecutionPolicy Bypass -File <script>`.

| Purpose | Command |
|---|---|
| Everything in Docker | `docker compose --env-file .env -f infrastructure/docker-compose.yml up -d --build --wait` |
| Database and cache containers | `docker compose --env-file .env -f infrastructure/docker-compose.yml up -d mysql redis` |
| Databases and accounts of the services | `infrastructure/scripts/provision-service-databases.ps1` |
| Start / stop the gateway and all services | `infrastructure/scripts/start-backend.ps1` / `stop-backend.ps1` |
| One service in a terminal | `cd backend && ./mvnw -pl <service> -am spring-boot:run -Dspring-boot.run.profiles=dev` |
| Backend build + tests | `cd backend && ./mvnw -T 2 clean verify` |
| Frontend dev server | `cd frontend && npm run dev` (http://localhost:5173) |
| Frontend checks | `cd frontend && npm run lint && npm test && npm run build` |
| End-to-end tests | `infrastructure/scripts/run-e2e.ps1` |

---

## 6. Prerequisites the user needs to provide or do

1. **Docker Desktop running** for the database, the backend tests, the end-to-end tests and Redis.
2. **MySQL choice**: decided, Docker MySQL on host port 3307.
3. **ngrok** account + CLI: installed and connected (needed for Phase 10).
4. **GitHub repository** + container registry + VPS details before Phases 11–12.

---

## 7. Risks

| Risk | Mitigation |
|---|---|
| Port 3306 already used by local MySQL | Docker MySQL mapped to 3307 |
| Microservice extraction becomes a rewrite | Strict module boundaries + interface-only cross-module calls from Phase 2 |
| Several JVMs exhaust laptop / VPS RAM | Monolith during feature work; since Phase 8 fixed heap limits per process (all five together about 1.5 GB); container limits in Phase 10 |
| Dashboard metrics not computable early | Show "unavailable" rather than invented numbers (CLAUDE.md §7) |
| Secrets leak | `.env` git-ignored from the first commit; `.env.example` holds placeholders only |
