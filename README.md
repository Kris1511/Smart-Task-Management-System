# TaskFlow — Smart Task Management System

A web application for teams to create projects, assign and track tasks, monitor deadlines and workload,
and receive in-app notifications.

- **Frontend:** React + Vite + TypeScript, React Router, TanStack Query, Tailwind CSS, Recharts
- **Backend:** Java 17, Spring Boot 4.2, Spring Security + JWT, Spring Data JPA, Flyway
- **Data:** MySQL 8, Redis
- **Delivery:** Docker Compose, GitHub Actions, Nginx

Requirements: [docs/SRS_v1.0.pdf](docs/SRS_v1.0.pdf) · Plan and phase status: [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md) ·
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
| 7 — Remaining screens | Done — analytics with trends, calendar, team members and workload, CSV reports (Admin/PM), profile and password change, notification and calendar settings, help |
| 8–12 | Not started |

API contracts: [docs/API_CONTRACTS.md](docs/API_CONTRACTS.md)

## Prerequisites

| Tool | Version |
|---|---|
| Node.js | 20+ (tested with 22) |
| Java | 17+ |
| Docker Desktop | Running, for MySQL / Redis |

Maven is **not** required globally — the backend ships a Maven Wrapper (`mvnw`, downloads Maven 3.10 on first use).

## Local setup

> **Phase 8 is in progress.** The backend is being split into services. Right now it is two processes
> (`auth-service` on 8081 and `taskflow-app` on 8080) with no gateway in front yet, and the existing data has not
> been copied to the new per-service databases. Until steps 7–8 of the phase are done, the steps below do **not** give
> a working web UI from this version. The last version that runs as one application is commit `a7a7cf5` (Phase 7).

Run every command from the repository root unless stated otherwise.

```bash
# 1. Environment — copy, then replace every placeholder with a long random value.
#    JWT_SECRET: openssl rand -base64 48
#    BOOTSTRAP_ADMIN_EMAIL / BOOTSTRAP_ADMIN_PASSWORD: the first administrator (see "Signing in")
cp .env.example .env

# 2. Database (MySQL 8.4 in Docker, bound to 127.0.0.1:3307)
docker compose --env-file .env -f infrastructure/docker-compose.yml up -d mysql
docker compose --env-file .env -f infrastructure/docker-compose.yml ps     # wait for "healthy"

# 3. Backend (http://localhost:8080) — reads the root .env, applies Flyway migrations on start
cd backend
./mvnw -pl taskflow-app -am spring-boot:run -Dspring-boot.run.profiles=dev
#   Windows PowerShell: .\mvnw.cmd -pl taskflow-app -am spring-boot:run "-Dspring-boot.run.profiles=dev"

# 4. Frontend (http://localhost:5173) — in a second terminal, from the repository root; proxies /api to the backend
cd frontend
npm install
npm run dev
```

Check the backend: `curl http://localhost:8080/actuator/health` → `{"status":"UP",...}`

### Signing in

On its first start against an **empty** database the backend creates one ADMIN from
`BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` (8–64 characters, mixing letters with digits or
symbols). Once any user exists these variables are ignored; remove the password from `.env` afterwards.
Sign in at http://localhost:5173 with that account and add everyone else under **User Management**.

Sessions: the access token (15 min) lives in memory; an HttpOnly refresh cookie (7 days, rotated on every
use) restores the session after a reload. Five failed sign-ins for one email (or twenty from one IP) within
15 minutes block further attempts for that window.

Stop the database with `docker compose --env-file .env -f infrastructure/docker-compose.yml down`
(data is kept in the `taskflow_mysql_data` volume; **do not** add `-v` unless you want to delete it).

## Backend

| Command (in `backend`) | Purpose |
|---|---|
| `./mvnw -T 2 clean verify` | Compile and run all tests, independent modules in parallel (needs Docker running — tests use Testcontainers MySQL). Keep `clean`: Phase 8 moves files between modules and old build output would be picked up |
| `./mvnw -pl <service> -am spring-boot:run -Dspring-boot.run.profiles=dev` | Run one service against the Docker MySQL from `.env` |
| `./mvnw -pl <service> -am spring-boot:test-run` | Run one service against a throwaway Testcontainers MySQL (no `.env` needed) |

`<service>` is `auth-service` or `taskflow-app`; `-am` builds the shared modules first. Modules of the build
(`backend/pom.xml`):

| Module | What it is | Port | Database |
|---|---|---|---|
| `taskflow-common` | Shared library: error format, JWT validation, `CurrentUser`, request IDs, paging, service-to-service calls, contracts between services, shared YAML defaults | – | – |
| `taskflow-test-support` | Test helpers: MySQL container, test tokens, fake user directory, checks every service must pass | – | – |
| `auth-service` | Users, sign-in, tokens, profiles, user administration | 8081 | `taskflow_auth` |
| `taskflow-app` | Not yet extracted: projects, tasks, notifications, dashboard, team, analytics, reports | 8080 | `taskflow_db` |

**Service-to-service calls** go to `/internal/**` with a short-lived service token signed with
`INTERNAL_TOKEN_SECRET` (never a user's token) through `ServiceClient`: 2 s connect and 5 s read timeout, at most two
retries where repeating is safe, and `503 SERVICE_UNAVAILABLE` when the other service does not answer.

Profiles: `dev` (local Docker MySQL, reads root `.env`), `prod` (every value from environment variables,
no defaults). Tests use no profile; Testcontainers supplies the database.

Structure — each top-level package is a module that is, or in Phase 8 becomes, its own service:

```
backend/taskflow-common/src/main/java/com/taskflow/
├── common/          error handling, correlation IDs, pagination, base entity, Clock,
│                    security/ (JWT validation, shared SecurityConfig + SecurityRules hook, CurrentUser, Role),
│                    internal/ (service tokens, /internal/** security, ServiceClient)
└── auth/api/        UserDirectory: how other services look up users, and its HTTP client

backend/auth-service/src/main/java/com/taskflow/
└── auth/            users, login, token issuing (auth/security), refresh tokens, rate limiting, user administration

backend/taskflow-app/src/main/java/com/taskflow/
├── config/          clients for modules that are already separate services
├── project/         projects, members, access rules (ProjectAccess); api/ = ProjectDirectory for other modules
├── task/            tasks, comments, history, progress; reads projects only via project.api
├── notification/    in-app notifications: task-event listener, due-soon reminders, read/unread
└── dashboard/       dashboard summary, composed from project.api, task.api and auth.api
```

Rules: a module never touches another module's entities or repositories; cross-module IDs are plain columns
(no cross-module foreign keys), and other modules read users only through `auth.api.UserDirectory`; each service's
schema is owned by its own Flyway migrations (`src/main/resources/db/migration`, file names prefixed with the module, e.g. `V1__auth_create_users.sql`); controllers return DTOs, never entities.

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
| `npm run dev` | Dev server on port 5173 (proxies `/api` to `localhost:8080`) |
| `npm run dev:demo` | Dev server with demo data, no backend needed |
| `npm run build` | Type-check and production build |
| `npm run typecheck` | TypeScript only |
| `npm run lint` | oxlint |
| `npm test` | Vitest + React Testing Library (run once) |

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
└── utils/        formatting helpers
```

## Local ports

| Component | Port |
|---|---|
| Frontend (Vite) | 5173 |
| API Gateway / backend | 8080 |
| Auth / Project / Task / Notification services (Phase 8) | 8081–8084 |
| MySQL (Docker) | **3307** (3306 is taken by a local MySQL) |
| Redis | 6379 |
