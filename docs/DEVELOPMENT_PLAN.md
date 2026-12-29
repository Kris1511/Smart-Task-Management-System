# TaskFlow — Development Plan (Phase 0)

Source of truth: `Smart_Task_Management_System_Complete_Web_Application_SRS.pdf` (v1.0) and `CLAUDE.md`.
This plan turns those into an ordered, verifiable build sequence. Each phase must meet its exit
criteria before the next one starts.

**Approved decisions (2026-12-17):** modular monolith first, extract in Phase 8 · Docker MySQL on host port 3307 ·
Phase 0 + Phase 1 approved to start.

**Phase status:** 0 ✅ · 1 ✅ · 2 ✅ · 3 ✅ (2026-12-17) · 4 ✅ (2026-12-18) · 5 ✅ (2026-12-18) · 6 ✅ (2026-12-18) · 7 ✅ (2026-12-18) · 8 in progress (steps 1–3 of 10 done: multi-module build + shared library, service-to-service plumbing, auth-service).

Phase 8 notes (in progress):
- Steps: 1 multi-module build ✅ · 2 service-to-service calls ✅ · 3 auth-service ✅ · 4 notification-service ·
  5 project-service · 6 task-service (with dashboard, team, analytics, reports) · 7 gateway · 8 database copy and
  start scripts · 9 end-to-end checks through the gateway · 10 docs.
- `auth-service` (8081) owns users and refresh tokens in `taskflow_auth`, with its own Flyway history (V1, V2, V6). It is the
  only service that issues access tokens; the others only validate them.
- The other modules look users up through `HttpUserDirectory` → `POST /internal/users/lookup`. If auth is down, requests
  that need user names or an active check fail with 503 and roll back; they never treat a user as missing.
- Contracts between services live in `taskflow-common` and keep their package (`com.taskflow.auth.api`). The real client
  is tested against the real endpoint in auth-service (`InternalUserLookupTest`); other services test with a fake.
- Between steps 3 and 8 the web UI cannot run from the working version (no gateway, data not copied yet).

Phase 7 notes:
- Every navigation screen now works on live data: Analytics, Calendar, Team Members, Reports, Notifications,
  Profile, Settings and Help. The Phase 1 placeholder component `UpcomingFeature` is no longer used.
- Team, Analytics and Reports live in the `dashboard` module, which still owns no tables: it composes
  `ProjectDirectory` (new: `memberships`, project status and dates in `ProjectInfo`), `TaskStatistics` (new:
  open load per assignee, counts per project, created/completed times, tasks open during a period) and
  `UserDirectory`. Phase 8 turns these interfaces into service clients.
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
- Trend chart colours are categorical slots 7 and 6 (violet, green), so they never repeat a task-status colour
  on the same page; validated with the data-viz palette validator. Every chart has a text or table twin.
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
  a notification failure never undoes a task change. In Phase 8 this becomes a message or internal call.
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
  unfinished tasks in the same transaction and records it in history (DONE tasks keep their assignee). In
  Phase 8 this event becomes a message or internal call. Deactivating a user does **not** unassign their
  tasks yet — the workload view in Phase 6 should surface tasks assigned to inactive users.
- Due dates: the UI picks a day and stores the end of that day in the user's timezone as a UTC instant.
- `status_rank` / `priority_rank` columns give workflow/severity sort order; tasks without a due date sort last.
- `task_history` records every field change (it will feed the Phase 6 team-activity heatmap). Comments cannot
  be edited or deleted yet.
- The task list is limited to live projects (or one explicitly chosen project). Visible project IDs are
  passed into the task query; revisit if an organisation has thousands of projects (Phase 8/9).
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
- The project module reads users only through the new `auth.api.UserDirectory` interface (Phase 8 → REST
  client). `GET /api/directory/users` is the people picker for ADMIN/PM.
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
  when auth runs on more than one instance (Phase 8/9).
- Role changes and deactivation revoke refresh tokens at once, but an access token already issued remains
  valid until it expires (≤ 15 min). `/api/auth/me` and refresh check `active` on every call. If immediate
  revocation is needed later, add a per-request active check or a short token deny-list in Redis.
- Behind a reverse proxy the client IP used for rate limiting comes from `X-Forwarded-For` only in the
  `prod` profile (`server.forward-headers-strategy: native`); Nginx must overwrite, not append, that header.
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
| Backend tests | JUnit 5, Mockito, MockMvc, Testcontainers (MySQL) | SRS §13 |

### Architecture approach — modular monolith first, then extract

As SRS §5 ("Microservices scope warning") and CLAUDE.md §6 recommend, Phases 2–7 build **one Spring Boot
application** with strict module boundaries. Phase 8 then extracts each module into its own service.

```
com.taskflow
├── common/        error handling, pagination, security utilities
├── auth/          users, login, JWT           → becomes auth-service (8081)
├── project/       projects, members           → becomes project-service (8082)
├── task/          tasks, comments, history    → becomes task-service (8083)
├── notification/  notifications               → becomes notification-service (8084)
└── dashboard/     read-only aggregation       → served by gateway-facing composition
```

Boundary rules that make the later extraction cheap:
- Each module owns its tables (prefixed migrations); **no JPA relations or repository calls across modules**.
- Modules talk only through a small public interface (e.g. `ProjectAccessApi.isMember(projectId, userId)`).
  In Phase 8 those interfaces get REST-client implementations with timeouts.
- Cross-module IDs (`owner_user_id`, `assignee_user_id`, `project_id` in tasks) are plain columns, never foreign keys.

---

## 3. Repository structure (target)

```
Smart Task Management System/
├── frontend/                 React + Vite + TS
├── backend/
│   ├── taskflow-app/         modular monolith (Phases 2–7)
│   ├── api-gateway/          Phase 8
│   ├── auth-service/         Phase 8
│   ├── project-service/      Phase 8
│   ├── task-service/         Phase 8
│   └── notification-service/ Phase 8
├── infrastructure/
│   ├── docker-compose.yml
│   ├── nginx/
│   └── scripts/
├── .github/workflows/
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
| 8 | Microservices & gateway | Spring Cloud Gateway (8080), extract auth/project/task/notification services (8081–8084), separate DBs (`auth_db`, `project_db`, `task_db`, `notification_db`), internal REST clients with timeouts and bounded retries | Each service starts on its own; full end-to-end workflow passes through the gateway; no service reads another's database |
| 9 | Redis caching | Cache-aside for `dashboard:user:{id}` (30–60 s), `project:{id}` (2–5 min), `project:{id}:task-summary` (30–60 s); eviction after commit; MySQL fallback if Redis is down (FR-10) | Tests for cache hit, miss, invalidation after task update, and Redis-down fallback |
| 10 | Docker & ngrok | Multi-stage Dockerfiles (non-root, pinned tags), full Compose stack with health checks, internal network, named volumes; ngrok exposes **only** the gateway | `docker compose up -d` from a clean state → all healthy; external call through the ngrok URL succeeds; MySQL/Redis not reachable externally |
| 11 | CI/CD | GitHub Actions: backend build+test, frontend lint+test+build, image build/push, protected deploy workflow with health check | Failing test fails the PR; successful main build publishes versioned images |
| 12 | Production readiness | Nginx + HTTPS, firewall, secrets, backups, rollback procedure, final README / deployment guide | Deployed, smoke-tested, rollback rehearsed |

### Vertical-slice priority
The SRS asks for a working slice first: **login → create project → create task → assign task → update status**.
Phases 1–5 deliver exactly that slice; everything after builds on a working app.

---

## 5. Commands (will be confirmed as each part is created)

| Purpose | Command |
|---|---|
| Frontend dev server | `cd frontend && npm run dev` (http://localhost:5173) |
| Frontend checks | `npm run lint && npm test && npm run build` |
| Backend build + tests | `cd backend && ./mvnw -T 2 clean verify` (all modules) |
| Backend run (dev) | `cd backend && ./mvnw -pl <service> -am spring-boot:run -Dspring-boot.run.profiles=dev` |
| Infrastructure | `docker compose -f infrastructure/docker-compose.yml up -d mysql redis` |

---

## 6. Prerequisites the user needs to provide or do

1. **Start Docker Desktop** before Phase 2 (Testcontainers) and Phase 9 (Redis).
2. **MySQL choice**: Docker MySQL on host port 3307 (recommended) **or** the existing local `MYSQL80` on 3306
   (then supply a dev user/password in a local, git-ignored `.env`).
3. **ngrok** account + CLI install before Phase 10.
4. **GitHub repository** + container registry + VPS details before Phases 11–12.

---

## 7. Risks

| Risk | Mitigation |
|---|---|
| Port 3306 already used by local MySQL | Docker MySQL mapped to 3307 |
| Microservice extraction becomes a rewrite | Strict module boundaries + interface-only cross-module calls from Phase 2 |
| Several JVMs exhaust laptop / VPS RAM | Monolith during feature work; set `-Xmx` per service in Phase 8/10 |
| Dashboard metrics not computable early | Show "unavailable" rather than invented numbers (CLAUDE.md §7) |
| Secrets leak | `.env` git-ignored from the first commit; `.env.example` holds placeholders only |
