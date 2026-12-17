# CLAUDE.md — Smart Task Management System

> **Purpose:** This file is the project-wide instruction guide for Claude Code (or another coding agent).
> Follow it before making changes. Treat the approved project SRS and the supplied TaskFlow dashboard
> screenshot as the product references. Build a working, secure web application in small, verifiable phases.

---

## 1. Project mission

Build **Smart Task Management System (TaskFlow)**, a responsive web application that helps teams:

- Create and manage projects.
- Add team members to projects.
- Create, assign, prioritize and track tasks.
- Monitor project progress, deadlines and team workload.
- Receive in-app notifications for important task events.
- View dashboards and reports based on real backend data.

The UI must follow the user's supplied **TaskFlow dashboard screenshot**: a clean, light interface; left navigation sidebar; top header with search, notifications and profile; summary cards; task-status distribution; priority chart; team activity; and team workload table.

The screenshot is a visual reference, not a source of fixed data. Do not hardcode its sample names, counts or percentages into the production UI. Use API data and realistic seed data only for development/demo environments.

## 2. Mandatory working rules for the coding agent

1. **Read before coding.** Inspect the existing repository, README, project SRS and this file before changing anything.
2. **Do not overwrite existing work blindly.** Preserve working code and conventions. Explain proposed structural changes before applying broad refactors.
3. **Implement incrementally.** Complete one phase and verify it before starting the next.
4. **Do not generate the entire application in one giant change.** Work in small, reviewable units.
5. **No fake completion.** Never claim a feature works unless you have run the relevant build/tests or clearly state what could not be verified.
6. **No placeholder business logic.** Avoid TODO implementations, mocked API responses or hardcoded dashboard totals in production paths.
7. **Keep frontend and backend contracts aligned.** Document endpoint changes and update both sides together.
8. **Security is mandatory.** Enforce authorization in backend services. Hiding a button in React is not authorization.
9. **Do not expose secrets.** Never commit `.env`, passwords, JWT signing keys, private keys, tokens or production connection strings.
10. **Ask before destructive actions.** Do not delete databases, migrations, branches, files or user data without explicit approval.
11. **Prefer simple, maintainable solutions.** Do not add Kafka, Kubernetes, service discovery, distributed tracing or other infrastructure unless the current phase requires it.
12. **Report progress clearly.** At the end of each task, list files changed, commands/tests run, results, remaining issues and the next recommended step.

If requirements conflict, use this priority:
1. Explicit user instruction in the current task.
2. Approved project SRS and latest user-provided design reference.
3. This `CLAUDE.md`.
4. Existing repository conventions, provided they do not violate security or correctness.
5. General engineering best practices.

## 3. Technology stack

Use these technologies unless the repository or user explicitly changes the decision.

### Frontend
- React.js
- Vite
- JavaScript or TypeScript: use the language already selected in the repository; prefer TypeScript for a new project.
- React Router
- Axios or Fetch for HTTP requests
- A consistent component and styling approach; reuse the existing setup rather than adding multiple UI libraries.
- Chart library only where needed for dashboard visualizations.

### Backend
- Java 21 (Java 17 is acceptable if required by the environment)
- Spring Boot 4.x (approved 2026-12-17: the 3.x line reached end of OSS support on 2026-06-30)
- Spring Security
- JWT access-token authentication
- Spring Data JPA / Hibernate
- Jakarta Bean Validation
- Maven unless the repository already uses Gradle
- JUnit 5, Mockito and Spring Boot Test

### Data and infrastructure
- MySQL 8.x as the system of record
- Redis for selected read-heavy cache entries
- Docker and Docker Compose
- Ngrok for temporary external access to local development APIs
- GitHub Actions for CI/CD
- Nginx and HTTPS for VPS production deployment

Use compatible, stable dependency versions. Do not upgrade major framework versions or replace the stack without a reason and user approval.

## 4. Product roles and permissions

### ADMIN
- Manage users and activate/deactivate accounts.
- View and manage all projects.
- Manage organization-level settings.
- View organization-wide reports.

### PROJECT_MANAGER
- Create and manage projects they own or are authorized to manage.
- Add and remove project members.
- Create, edit and assign tasks within accessible projects.
- View project progress and workload.

### EMPLOYEE
- View projects they are members of.
- View tasks assigned to them and permitted project tasks.
- Update permitted task fields and status.
- View and mark their own notifications as read.

### Authorization requirements
- Default-deny protected resources.
- Validate both role and resource membership.
- Never trust `userId`, role, owner ID or permission values supplied by the browser.
- Derive the authenticated user identity from a validated token.
- Apply the same access rules to list, detail, update, delete, export and report endpoints.
- Add tests for both allowed and denied access paths.

## 5. Core domain rules

### Task status
Use exactly these initial values:
- `TODO`
- `IN_PROGRESS`
- `IN_REVIEW`
- `DONE`
- `BLOCKED`

### Task priority
Use exactly these initial values:
- `LOW`
- `MEDIUM`
- `HIGH`
- `URGENT`

### Other rules
- Every task belongs to exactly one project.
- A task has one assignee in the MVP.
- A project has an owner and can have multiple members.
- Only project members and ADMIN users can access a project.
- Only authorized roles can create projects and assign tasks.
- Store timestamps in UTC; display dates in the user's local timezone.
- Prefer soft deletion for projects/tasks where auditability is needed.
- Validate that an assignee is an eligible member of the task's project.
- Do not permit invalid status or priority values.
- Keep created/updated timestamps consistent.

## 6. Architecture and service boundaries

Use the following target services:

| Component | Responsibility |
|---|---|
| React frontend | Web UI, routing, forms, client-side state |
| API Gateway | Single public API entry point and routing |
| Auth Service | Login, user identity, roles and token issuing |
| Project Service | Projects, project membership and project summaries |
| Task Service | Tasks, assignments, status, priority, comments and filters |
| Notification Service | In-app notifications and read/unread state |
| MySQL | Persistent service-owned data |
| Redis | Cache for selected read-heavy data |

Suggested local ports:

| Component | Port |
|---|---:|
| React/Vite | 5173 |
| API Gateway | 8080 |
| Auth Service | 8081 |
| Project Service | 8082 |
| Task Service | 8083 |
| Notification Service | 8084 |
| MySQL | 3306 |
| Redis | 6379 |

### Microservice data ownership
- Each service owns its schema/database and accesses it only through its own repository layer.
- A service must not directly query another service's tables.
- IDs referenced across service boundaries are logical references, not cross-database foreign keys.
- Validate cross-service references through a service API or trusted internal contract.
- For the initial MVP, synchronous REST between services is acceptable.
- Use timeouts and bounded retries. Do not create unbounded retry loops.
- A message broker is optional future work, not an MVP dependency.

### Delivery strategy
First make the main workflow work end-to-end. If independent services make early development too complex, implement clear modules first and extract services incrementally. Do not create empty microservices just to satisfy a diagram.

## 7. UI/UX requirements

### Overall style
Follow the supplied TaskFlow dashboard reference:
- Light background with white content panels.
- Blue as the primary accent.
- Rounded cards and restrained shadows/borders.
- Left sidebar navigation.
- Top bar with welcome text, search, notification control and user profile.
- Clear typography, consistent spacing and accessible contrast.
- Responsive desktop, tablet and mobile behavior.

Do not copy brand names or sample personal details from the screenshot unless the user explicitly asks. Use **TaskFlow** as the working product name; make it easy to change later.

### Navigation items
- Dashboard
- Tasks
- Projects
- Analytics
- Calendar
- Team Members
- Reports
- Settings
- Help & Support
- Logout

Show navigation entries according to role, but still enforce access on the backend.

### Dashboard widgets
- KPI cards: Active Projects, Utilization Rate, Average Completion Time and At-Risk Projects.
- Task Status Distribution.
- Task Priority Distribution.
- Team Activity.
- Team Workload table.

All widgets must be populated from backend APIs. If a metric cannot yet be calculated correctly, omit it or label it as unavailable; do not invent a number.

### Required screens
1. Login
2. Dashboard
3. Tasks list/board and task details
4. Projects list and project details
5. Analytics
6. Calendar
7. Team Members
8. Reports
9. Notifications
10. Profile and Settings

### UI behavior
- Every data-driven screen needs loading, empty, error and success states.
- Forms need client-side validation and must also rely on backend validation.
- Use pagination/server-side filtering for large lists.
- Confirm destructive actions.
- Keep keyboard navigation and accessible labels.
- Do not put secrets or authorization logic in local storage or client-only code.
- Avoid unnecessary animations and excessive dependencies.

## 8. API conventions

Expose external APIs through the Gateway with `/api` prefix.

Initial endpoint plan:

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/auth/login` | Login |
| GET | `/api/auth/me` | Current user |
| POST | `/api/projects` | Create project |
| GET | `/api/projects` | List accessible projects |
| GET | `/api/projects/{projectId}` | Project details |
| POST | `/api/projects/{projectId}/members` | Add project member |
| POST | `/api/tasks` | Create task |
| GET | `/api/tasks` | List/filter tasks |
| GET | `/api/tasks/{taskId}` | Task details |
| PUT | `/api/tasks/{taskId}` | Update task |
| PATCH | `/api/tasks/{taskId}/status` | Update status |
| GET | `/api/notifications` | Current user's notifications |
| PATCH | `/api/notifications/{id}/read` | Mark notification read |
| GET | `/api/dashboard/summary` | Dashboard summary |

### API rules
- Use request/response DTOs; do not expose JPA entities directly.
- Use consistent JSON naming and error formats.
- Return appropriate status codes: 200, 201, 204, 400, 401, 403, 404 and 409.
- Validate request bodies using Jakarta Bean Validation.
- Add pagination parameters such as `page`, `size` and `sort` to list endpoints.
- Do not return password hashes, refresh-token secrets or internal security data.
- Document API contracts and keep frontend API clients synchronized.
- Add request/correlation IDs to logs where practical.

## 9. Database design guidance

Use service-owned schemas. A practical local MySQL instance can host multiple logical databases.

### Auth Service
`users`
- `id`
- `full_name`
- `email` (unique)
- `password_hash`
- `role`
- `active`
- `created_at`
- `updated_at`

Optional `refresh_tokens` if refresh-token rotation is implemented. Store token hashes, not raw refresh tokens.

### Project Service
`projects`
- `id`
- `name`
- `description`
- `owner_user_id`
- `status`
- `start_date`
- `end_date`
- `created_at`
- `updated_at`
- `deleted_at`

`project_members`
- `id`
- `project_id`
- `user_id`
- `project_role`
- `joined_at`

Add a unique constraint on `(project_id, user_id)`.

### Task Service
`tasks`
- `id`
- `project_id`
- `title`
- `description`
- `assignee_user_id`
- `reporter_user_id`
- `status`
- `priority`
- `due_at`
- `created_at`
- `updated_at`
- `deleted_at`

Optional tables:
- `task_comments`
- `task_history`

### Notification Service
`notifications`
- `id`
- `recipient_user_id`
- `type`
- `title`
- `message`
- `reference_type`
- `reference_id`
- `is_read`
- `created_at`

Add indexes for common filters and sort columns. Use migrations (Flyway or Liquibase) rather than relying on Hibernate schema auto-update in production.

## 10. Authentication and security rules

- Hash passwords using BCrypt or Argon2.
- Use short-lived JWT access tokens.
- Validate JWT signature, expiry, issuer and audience as applicable.
- Never accept a role sent by the frontend as proof of authorization.
- Keep signing keys in environment secrets or a secret manager.
- Do not log credentials, full JWTs, refresh tokens or sensitive personal data.
- Configure CORS for known frontend origins; avoid wildcard origins with credentials.
- Add rate limiting for login and sensitive endpoints where practical.
- Use least-privilege database accounts.
- Use HTTPS in production.
- Return generic authentication errors that do not disclose whether an email exists.
- Test unauthorized and forbidden requests.

## 11. Redis caching rules

MySQL remains the source of truth. Redis is an optimization only.

Initial cache candidates:
- Dashboard summary: `dashboard:user:{userId}` — 30–60 seconds.
- Project summary: `project:{projectId}` — 2–5 minutes, only if permission-safe.
- Project task summary: `project:{projectId}:task-summary` — 30–60 seconds.

Rules:
- Use cache-aside: check Redis, load MySQL on miss, then cache the result.
- Include user/tenant scope in keys when results depend on permissions.
- Evict/update relevant keys after successful database writes.
- Do not cache sensitive data unnecessarily.
- Handle Redis unavailability gracefully by falling back to MySQL.
- Add tests for cache hit, cache miss, invalidation and stale-data behavior.
- Do not claim a performance improvement without measuring it.

## 12. Docker and local development

Use Docker Compose for MySQL, Redis and application services once their Dockerfiles exist.

Requirements:
- Use named volumes for local persistent data.
- Add health checks and service dependencies where appropriate.
- Keep MySQL and Redis on an internal Docker network.
- Do not expose database ports to the public internet.
- Use `.env.example` with placeholder values; keep actual `.env` files ignored by Git.
- Pin image tags; avoid `latest` for reproducible environments.
- Use non-root runtime users where practical.
- Keep production secrets outside the image.

Useful commands (adapt to the repository):
```bash
docker compose up -d mysql redis
docker compose ps
docker compose logs -f
docker compose build
docker compose up -d
docker compose down
```

Do not run destructive volume removal commands such as `docker compose down -v` unless the user explicitly approves data deletion.

## 13. Ngrok usage

Ngrok is for temporary development/testing exposure, not production hosting.

Example:
```bash
ngrok http 8080
```

This exposes the local API Gateway. Use the generated HTTPS URL for a controlled external API test or webhook callback.

Safety:
- Never expose MySQL, Redis, actuator administration endpoints or internal service ports.
- Use test data only.
- Keep authentication enabled.
- Restrict tunnel access where possible.
- Do not paste secrets into URLs.
- Stop the tunnel after testing.
- Configure CORS for the actual frontend origin.
- Do not treat an Ngrok URL as a permanent production URL.

## 14. Testing requirements

### Backend
- JUnit 5 and Mockito unit tests.
- Spring Boot integration tests.
- Repository tests for important persistence behavior.
- Test validation, permissions, service boundaries and error responses.
- Use Testcontainers for realistic MySQL/Redis integration tests where practical.

### Frontend
- Component and form tests.
- API loading/error/empty-state tests.
- Route/role behavior tests.
- Validate responsive layout manually or with browser automation.

### End-to-end scenarios
At minimum test:
1. Valid login and invalid login.
2. Admin creates or activates a user.
3. Project Manager creates a project.
4. Project Manager adds a member.
5. Project Manager creates and assigns a task.
6. Employee sees the assigned task.
7. Employee updates task status.
8. Notification appears for the relevant user.
9. Dashboard metrics update correctly.
10. Unauthorized user cannot access another project's data.
11. Cache invalidation occurs after a relevant write.

Never weaken or remove a failing test simply to get a green build. Fix the implementation or explain why the test expectation is incorrect.

## 15. CI/CD requirements

Use GitHub Actions.

### Pull request / CI workflow
- Checkout repository.
- Set up supported Java and Node versions.
- Build backend modules.
- Run backend tests.
- Install frontend dependencies using the lockfile.
- Run frontend lint and tests.
- Build the frontend.
- Fail the workflow if any required step fails.

### Delivery / deployment workflow
Only after CI succeeds:
- Build versioned Docker images.
- Push images to a container registry using GitHub Secrets.
- Deploy to the VPS through a restricted SSH deployment user or approved deployment mechanism.
- Run health checks.
- Keep the previous working image available for rollback.

Use pinned action versions and least-privilege workflow permissions. Never print secrets in workflow logs. Protect production deployment with branch/environment restrictions.

## 16. Production deployment

Target topology:

```text
Internet
   |
 HTTPS
   |
 Nginx
   |---- /       -> React production build
   |
   +---- /api/*  -> Spring Cloud Gateway
                       |
                       +--> Auth Service
                       +--> Project Service
                       +--> Task Service
                       +--> Notification Service
                                  |
                         Private Docker network
                            |           |
                          MySQL       Redis
```

Production checklist:
- Linux VPS with sufficient CPU/RAM for the selected services.
- Non-root deployment user and SSH key authentication.
- Firewall allows only required ports (normally SSH, HTTP and HTTPS).
- MySQL and Redis are not publicly exposed.
- Nginx reverse proxy and TLS certificate configured.
- Production environment variables/secrets secured.
- Database migrations and backups in place.
- Health checks, logs, disk and memory monitoring configured.
- Versioned deployment and rollback procedure documented.

Do not assume a single small VPS can run unlimited services. Measure resource usage and tune JVM/container memory.

## 17. Required repository structure

Adapt to the existing repository if it already has a structure. For a new repository, use:

```text
smart-task-management/
├── frontend/
│   ├── src/
│   │   ├── api/
│   │   ├── components/
│   │   ├── features/
│   │   │   ├── auth/
│   │   │   ├── dashboard/
│   │   │   ├── projects/
│   │   │   ├── tasks/
│   │   │   ├── notifications/
│   │   │   ├── analytics/
│   │   │   ├── calendar/
│   │   │   └── team/
│   │   ├── layouts/
│   │   ├── routes/
│   │   ├── hooks/
│   │   └── utils/
│   └── Dockerfile
├── backend/
│   ├── api-gateway/
│   ├── auth-service/
│   ├── project-service/
│   ├── task-service/
│   └── notification-service/
├── infrastructure/
│   ├── docker-compose.yml
│   ├── nginx/
│   └── scripts/
├── .github/
│   └── workflows/
├── docs/
├── .env.example
├── .gitignore
├── README.md
└── CLAUDE.md
```

## 18. Step-by-step implementation plan

Do not skip ahead. Mark a phase complete only when its exit criteria pass.

### Phase 0 — Repository discovery and plan
- Inspect repository, existing code, README and environment.
- Identify current frontend/backend framework versions and build commands.
- Identify whether this is a new project or an existing project.
- Present a proposed implementation plan and any conflicts before large changes.

**Exit criteria:** A written plan, confirmed structure and known commands to build/test the repository.

### Phase 1 — Frontend foundation and design system
- Set up React/Vite if not already present.
- Create responsive app shell, sidebar and top header.
- Implement route structure and reusable buttons, cards, tables, badges, dialogs and form fields.
- Match the supplied TaskFlow dashboard design.
- Use temporary clearly labeled demo fixtures only until APIs are available.

**Exit criteria:** Responsive layout and navigation render without console errors.

### Phase 2 — Backend foundation
- Set up Spring Boot project(s), configuration profiles and standard package structure.
- Configure MySQL connection and migrations.
- Add DTOs, validation, exception handling and health endpoints.
- Add unit/integration test baseline.

**Exit criteria:** Application starts and a tested sample persistence/API flow works.

### Phase 3 — Authentication and authorization
- Implement user model, password hashing and login.
- Issue and validate JWT access tokens.
- Implement role-based and resource-level authorization.
- Connect React login and protected routes.

**Exit criteria:** Login works and protected API tests prove access is correctly restricted.

### Phase 4 — Projects and membership
- Implement project create/list/detail/update/archive.
- Implement project membership management.
- Add permission checks and pagination.
- Connect Projects UI.

**Exit criteria:** An authorized manager can create a project and manage its members; non-members are denied.

### Phase 5 — Tasks and workflow
- Implement task create/list/detail/update/delete or archive.
- Implement assignment, priority, due date and status transition.
- Add filters, sorting, pagination and task history if needed.
- Connect Tasks UI and task detail view.

**Exit criteria:** The full project/task workflow works through the browser and APIs.

### Phase 6 — Dashboard and notifications
- Implement dashboard aggregation APIs.
- Implement task assignment and update notifications.
- Build dashboard charts and workload table using live API data.
- Add unread/read behavior.

**Exit criteria:** Dashboard values match persisted data and notification behavior is tested.

### Phase 7 — Remaining web screens
- Analytics
- Calendar
- Team Members
- Reports
- Profile and Settings
- Help & Support entry point

**Exit criteria:** All required navigation screens have useful working behavior, not empty placeholder pages.

### Phase 8 — Microservice boundaries and gateway
- Confirm service ownership and API contracts.
- Configure Gateway routing.
- Move/extract modules into independently runnable services if not already separated.
- Implement service-to-service calls with timeouts and error handling.
- Verify no service accesses another service's database directly.

**Exit criteria:** Services start independently and the end-to-end workflow works through the Gateway.

### Phase 9 — Redis
- Add Redis configuration.
- Cache only selected read-heavy endpoints.
- Add TTL and explicit invalidation.
- Add fallback behavior and cache tests.

**Exit criteria:** Cache hit/miss and invalidation behavior are demonstrated and verified.

### Phase 10 — Docker and Ngrok
- Add Dockerfiles and Compose services.
- Add health checks, networks and persistent local volumes.
- Verify full stack starts from a clean environment.
- Use Ngrok to expose only the Gateway for a controlled external test.

**Exit criteria:** Documented Docker startup works; external test succeeds without exposing databases.

### Phase 11 — CI/CD
- Add GitHub Actions build and test workflows.
- Add image build/publish workflow.
- Add protected deployment workflow and health check.
- Document rollback.

**Exit criteria:** A pull request runs checks and a successful approved release can be deployed.

### Phase 12 — Production readiness
- Configure Nginx, HTTPS, firewall, environment secrets and backups.
- Run security and end-to-end regression tests.
- Verify logs, health checks and rollback.
- Update README and deployment guide.

**Exit criteria:** Application is deployed, smoke-tested and recoverable.

## 19. Definition of done for every feature

A feature is complete only when:
- Requirements and access rules are understood.
- Backend validation and authorization are implemented.
- API contract is documented.
- Frontend loading, empty, success and error states are handled.
- Relevant tests are added and pass.
- No secrets or debug-only shortcuts are introduced.
- Build/lint checks pass.
- The README or technical docs are updated if setup/behavior changed.

## 20. Agent task workflow

For each user request, follow this routine:

1. Restate the specific outcome in one sentence.
2. Inspect relevant files before editing.
3. Identify dependencies and affected modules.
4. Propose a small plan for multi-file or architectural work.
5. Implement only the requested scope.
6. Run the narrowest relevant tests first, then broader checks where practical.
7. Inspect the diff for accidental changes, secrets, debug code and generated files.
8. Summarize:
   - What changed.
   - Files created/modified.
   - Commands and tests run.
   - Pass/fail results.
   - Known limitations.
   - Recommended next step.

If a command cannot be run because a dependency, service or credential is unavailable, state that clearly and provide the exact command the user should run.

## 21. First instruction when starting this project

When Claude Code first opens this repository:

1. Read this `CLAUDE.md` fully.
2. Inspect the repository tree and existing README.
3. Check installed Java, Maven/Gradle, Node, npm and Docker versions.
4. Determine whether the repository is empty or contains an existing application.
5. Do not immediately generate all services.
6. Produce a concise discovery report and Phase 0 plan.
7. Wait for the user's approval before large-scale scaffolding or destructive changes.

**The first deliverable is a verified development plan, not a mass code generation.**
