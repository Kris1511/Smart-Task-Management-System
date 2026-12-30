# TaskFlow — API Contracts

Frontend types live in `frontend/src/api/types.ts`. **Change both together.**
All endpoints are served under `/api` through the gateway. JSON uses camelCase. Timestamps are ISO-8601 UTC (`…Z`).

Everything described here is implemented; what a later phase will add is marked with that phase. Which service answers which
path: [Gateway](#gateway). How the services depend on each other: [README](../README.md#architecture).

**Authentication.** Every endpoint requires `Authorization: Bearer <accessToken>` unless marked *public*
(default-deny). Public: `POST /api/auth/login`, `/refresh`, `/logout`, and `GET /actuator/health/**`.

---

## Conventions

### Error body (every non-2xx response)

```json
{
  "timestamp": "2026-12-17T14:00:00Z",
  "status": 400,
  "error": "VALIDATION_FAILED",
  "message": "Request is invalid.",
  "path": "/api/tasks",
  "requestId": "3f2c9a1e-…",
  "fieldErrors": [{ "field": "title", "message": "must not be blank" }]
}
```

`fieldErrors` is present for validation failures (400) and for business-rule 400s tied to one input field
(e.g. a wrong current password on `POST /api/auth/me/password` names `currentPassword`). `requestId` matches the `X-Request-Id`
response header and the server log lines for that request (implemented in Phase 2). A client may send its
own `X-Request-Id` (8–64 chars of `A–Z a–z 0–9 . _ -`); anything else is replaced.

| `error` code | Status | When |
|---|---|---|
| `VALIDATION_FAILED` | 400 | Bean Validation failed on body or parameters (`fieldErrors` lists each field) |
| `MALFORMED_REQUEST` | 400 | Body missing or not valid JSON |
| `BAD_REQUEST` | 400 | Wrong parameter type, missing parameter, or a business rule rejected the input |
| `UNAUTHORIZED` | 401 | Missing, invalid or expired token; bad sign-in credentials; expired session |
| `FORBIDDEN` | 403 | Authenticated but not allowed |
| `NOT_FOUND` | 404 | Unknown path or resource |
| `METHOD_NOT_ALLOWED` | 405 | Wrong HTTP method |
| `CONFLICT` | 409 | Duplicate / constraint violation / concurrent modification |
| `TOO_MANY_REQUESTS` | 429 | Too many failed sign-ins; `Retry-After` header gives seconds to wait |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Body not `application/json` |
| `INTERNAL_ERROR` | 500 | Unexpected error — details only in server logs, found via `requestId` |
| `SERVICE_UNAVAILABLE` | 503 | A TaskFlow service the request needs is not available. The request did not complete; try again shortly |
| `GATEWAY_TIMEOUT` | 504 | The service got the request but did not answer the gateway within 30 s, or dropped the connection. A change may have been saved: check before repeating it |

| Status | Meaning |
|---|---|
| 200 | Read / update succeeded |
| 201 | Created |
| 204 | Deleted, no body |
| 400 | Validation error |
| 401 | Missing / invalid / expired token, or bad login credentials |
| 403 | Authenticated but not allowed |
| 404 | Not found (also used where revealing existence would leak data) |
| 409 | Conflict (e.g. duplicate email, duplicate project member) |
| 429 | Rate limited (failed sign-ins) |
| 503, 504 | A service is unavailable / did not answer in time |

### Gateway

The gateway on port 8080 is the only entry point. It holds no secrets and makes no access decisions: it passes
`Authorization` and cookies on, and each service validates the token itself.

| Path | Service |
|---|---|
| `/api/auth/**`, `/api/users/**`, `/api/directory/**` | auth-service |
| `/api/projects/**` | project-service |
| `/api/tasks/**`, `/api/dashboard/**`, `/api/team/**`, `/api/analytics/**`, `/api/reports/**` | task-service |
| `/api/notifications/**` | notification-service |
| `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` | the gateway's own health |
| anything else, including `/internal/**` | `404`, with or without a token; no service is asked |

- Paths may contain only letters, digits and `- _ ~ .`: encoded characters, `;`, `//` and segments starting with a dot
  get `400` (`BAD_REQUEST`). User input belongs in the query string or the body.
- Each request is sent once; the gateway never repeats one.
- `X-Request-Id` is set here and shared by every service the request reaches. `X-Forwarded-*` and `Forwarded` from the
  client are dropped; services get the client address the gateway saw in `X-Forwarded-For`.
- Cross-origin rules (`CORS_ALLOWED_ORIGINS`, exact origins) are applied here only. A request from another origin gets `403`.
- Under a routed path, a request without a valid token gets `401` even if the exact path does not exist.

### Pagination

Request: `?page=0&size=20&sort=dueAt,asc`
Response:

```json
{ "content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0 }
```

### Enums

| Enum | Values |
|---|---|
| Role | `ADMIN`, `PROJECT_MANAGER`, `EMPLOYEE` |
| TaskStatus | `TODO`, `IN_PROGRESS`, `IN_REVIEW`, `DONE`, `BLOCKED` |
| TaskPriority | `LOW`, `MEDIUM`, `HIGH`, `URGENT` |
| WorkloadStatus | `LIGHT`, `BALANCED`, `HIGH`, `OVERLOADED` |

---

## Health (implemented — Phase 2)

| Endpoint | Access | Response |
|---|---|---|
| `GET /actuator/health` | public | `{"status":"UP","groups":["liveness","readiness"]}` — no component details |
| `GET /actuator/health/liveness` | public | Liveness probe |
| `GET /actuator/health/readiness` | public | Readiness probe |

No other actuator endpoint is exposed, not even the list at `/actuator`. Through the gateway these are the gateway's own
health, not the services'; on the production server Nginx passes on only `/api/`, so `/actuator` cannot be reached at all.

---

## Auth (implemented — Phase 3)

Tokens:

- **Access token** — HS256 JWT, 15 minutes (`JWT_ACCESS_TOKEN_TTL_SECONDS`). Claims: `iss`, `aud`
  (`taskflow-api`), `sub` (user ID), `role`, `iat`, `exp`, `jti`. Returned in the response body; the
  frontend keeps it **in memory only**.
- **Refresh token** — random 256-bit value, 7 days, sent **only** as the cookie
  `taskflow_refresh` (`HttpOnly; SameSite=Strict; Path=/api/auth; Secure` outside local dev). The server
  stores only its SHA-256 hash. Each use rotates it; presenting an already-rotated token more than
  30 s later is treated as theft and revokes that whole sign-in session.

Responses that issue tokens carry `Cache-Control: no-store`.

### `POST /api/auth/login` · public

Request:

```json
{ "email": "employee@example.com", "password": "…" }
```

200 (and `Set-Cookie: taskflow_refresh=…`):

```json
{
  "accessToken": "<JWT>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "user": {
    "id": 104, "fullName": "Alex Employee", "email": "employee@example.com", "role": "EMPLOYEE",
    "jobTitle": "Frontend developer", "active": true,
    "createdAt": "2026-12-01T09:00:00Z", "updatedAt": "2026-12-01T09:00:00Z"
  }
}
```

- Email is matched case-insensitively.
- **401 `Invalid email or password.`** for an unknown email, a wrong password **and** a deactivated
  account — same body, similar timing.
- 400 `VALIDATION_FAILED` for a malformed email or empty password.
- **429** after 5 failed attempts for one email, or 20 from one IP, within 15 minutes (`Retry-After`).
  Limits are per server instance (in memory).

### `POST /api/auth/refresh` · public (cookie)

No body. Uses the `taskflow_refresh` cookie. 200: same body as login, plus a **new** refresh cookie.
401 (and a clearing `Set-Cookie`) if the cookie is missing, unknown, expired, revoked or reused, or the
account was deactivated. The frontend calls this on page load (to restore the session) and when a call
returns 401 (then retries the call once).

### `POST /api/auth/logout` · public (cookie)

No body. Revokes the cookie's sign-in session and clears the cookie. Always 204.

### `GET /api/auth/me` · authenticated

200: the `user` object above. 401 if the account has since been deactivated.

### `PATCH /api/auth/me` · authenticated (Phase 7)

Edits the caller's own profile. Role, email and active state cannot be changed here (ADMIN uses `/api/users`).

```json
{ "fullName": "Alex Employee", "jobTitle": "Frontend developer" }
```

`fullName` required, ≤ 100 chars (trimmed); `jobTitle` ≤ 100 chars, empty or omitted clears it. 200: the
updated `user` object. 400 `VALIDATION_FAILED` otherwise.

### `POST /api/auth/me/password` · authenticated (Phase 7)

```json
{ "currentPassword": "…", "newPassword": "…" }
```

200: same body as login, plus a **new** refresh cookie (`Cache-Control: no-store`). Every other sign-in session
of the user is revoked (`PASSWORD_CHANGED`); the caller stays signed in with the new session.

- 400 `BAD_REQUEST` `Current password is incorrect.` with `fieldErrors[0].field = "currentPassword"`. Counts as a
  failed sign-in for rate limiting: **429** after 5 within 15 minutes.
- 400 with `fieldErrors[0].field = "newPassword"` when the new password breaks the policy (8–64 characters,
  letters mixed with numbers or symbols, at most 72 UTF-8 bytes) or equals the current one.

---

## Users (implemented — Phase 3) · ADMIN only

Every endpoint returns **403** for `PROJECT_MANAGER` and `EMPLOYEE` (checked by URL rule and by
`@PreAuthorize`). Users are deactivated, never deleted. No response ever contains a password or hash.

### `GET /api/users`

Query: `q` (matches name, email or job title; case-insensitive; `%`/`_` are literal), `role`, `active`
(`true`/`false`), `page` (≥ 0), `size` (1–100, default 20), `sort` = `fullName|email|role|createdAt|active`
with `,asc|desc` (default `fullName,asc`). 200: page of `user` objects. 400 for an unknown sort field,
bad direction or out-of-range paging.

### `GET /api/users/{id}`

200 `user`; 404 if unknown.

### `POST /api/users`

```json
{ "fullName": "Anu Rao", "email": "anu@example.com", "password": "…", "role": "EMPLOYEE", "jobTitle": "QA" }
```

201 with `Location: /api/users/{id}` and the `user`. `jobTitle` optional. 400 for validation or a weak
password (8–64 characters, not only letters or only digits); **409** if the email exists (any case).

### `PATCH /api/users/{id}`

Partial update — omitted fields are unchanged; `"jobTitle": ""` clears it.

```json
{ "fullName": "Anu Rao", "role": "PROJECT_MANAGER", "jobTitle": "QA lead", "active": false }
```

200 `user`. 400 if an admin tries to change **their own** role or deactivate **themselves**.
Changing a role or deactivating revokes the user's refresh tokens, so other sessions end at their next
refresh. **An access token already issued stays valid until it expires (≤ 15 minutes)**; `GET /api/auth/me`
and refresh reject deactivated users immediately.

### `POST /api/users/{id}/password`

`{ "password": "…" }` → 204. Same password rules as create. Signs the user out of every session.

---

## Directory (implemented — Phase 4) · ADMIN, PROJECT_MANAGER

### `GET /api/directory/users`

People picker for adding project members. Query: `q` (name, email or job title, case-insensitive),
`limit` (1–50, default 20). Returns **active users only**, sorted by name, as a plain array (not paged):

```json
[{ "id": 12, "fullName": "Nila Rao", "email": "nila@example.com", "jobTitle": "Designer", "role": "EMPLOYEE", "active": true }]
```

403 for EMPLOYEE.

---

## Projects (implemented — Phase 4)

Access rules (enforced in the service layer for every endpoint):

| Who | View project & members | Edit, archive/restore, manage members |
|---|---|---|
| ADMIN | every project | every project |
| PROJECT_MANAGER with project role OWNER or MANAGER | yes | yes |
| Any other member (incl. EMPLOYEE) | yes | **403** |
| Not a member | **404** (existence is not revealed) | **404** |

Project roles: `OWNER` (the creator; exactly one, cannot be changed or removed), `MANAGER` (only for
PROJECT_MANAGER or ADMIN accounts), `MEMBER`. Project status: `PLANNING`, `ACTIVE`, `ON_HOLD`, `COMPLETED`.
Archiving is separate from status: it sets `archivedAt` (soft delete) and makes the project read-only —
writes return **409** until it is restored.

Project object:

```json
{
  "id": 7, "name": "Website relaunch", "description": "New marketing site",
  "status": "ACTIVE", "startDate": "2027-01-04", "endDate": "2027-03-31",
  "owner": { "id": 3, "fullName": "Ravi Kumar" },
  "memberCount": 4,
  "myRole": "OWNER",
  "canManage": true,
  "archived": false, "archivedAt": null,
  "createdAt": "2026-12-18T08:30:00Z", "updatedAt": "2026-12-18T08:30:00Z"
}
```

`startDate` / `endDate` are calendar dates (`YYYY-MM-DD`, no time zone). `myRole` is null for an admin who
is not a member. `canManage` is computed by the server; the UI uses it only to show or hide controls.
Task progress comes from the task service: `GET /api/tasks/progress` (below). `memberCount` and `owner.fullName` may come from a
short-lived cache ([README](../README.md#cache)): membership changes show at once, a changed owner name within 2 minutes.

### `POST /api/projects` · ADMIN, PROJECT_MANAGER

```json
{ "name": "Website relaunch", "description": "…", "status": "ACTIVE", "startDate": "2027-01-04", "endDate": "2027-03-31" }
```

Only `name` is required (1–120 chars); `description` ≤ 2000; `status` defaults to `ACTIVE`. 201 with
`Location` and the project. The caller becomes OWNER and first member. 403 for EMPLOYEE; 400 if
`endDate` is before `startDate`.

### `GET /api/projects`

Query: `q` (name contains), `status`, `archived` (`false` default; `true` lists archived projects),
`page`, `size` (1–100), `sort` = `name|status|startDate|endDate|createdAt|updatedAt` with `,asc|desc`
(default `updatedAt,desc`). Non-admins only ever get projects they are a member of.

### `GET /api/projects/{projectId}`

200 project (archived projects included); 404 if unknown or not visible.

### `PUT /api/projects/{projectId}` · manage

Full replacement of `name`, `description`, `status` (required), `startDate`, `endDate`; null clears
an optional field. 200 project.

### `DELETE /api/projects/{projectId}` · manage

Archives (soft delete). 204, idempotent.

### `POST /api/projects/{projectId}/restore` · manage

200 project.

### `GET /api/projects/{projectId}/members` · view

Array, owner first, then managers, then members by name:

```json
[{ "userId": 3, "fullName": "Ravi Kumar", "email": "ravi@example.com", "jobTitle": null,
   "role": "PROJECT_MANAGER", "active": true, "projectRole": "OWNER", "joinedAt": "2026-12-18T08:30:00Z" }]
```

`active: false` marks a member whose account was deactivated (they stay listed).

### `POST /api/projects/{projectId}/members` · manage

`{ "userId": 12, "projectRole": "MEMBER" }` (`projectRole` optional, default MEMBER). 201 with the member.
400 if the user does not exist or is inactive, for `OWNER`, or for `MANAGER` on an EMPLOYEE account;
409 if already a member.

### `PATCH /api/projects/{projectId}/members/{userId}` · manage

`{ "projectRole": "MANAGER" }` → 200 member. 400 for the owner or an invalid role; 404 if not a member.

### `DELETE /api/projects/{projectId}/members/{userId}` · manage

204. 400 for the owner; 404 if not a member. The removed user immediately loses access to the project.

The removed member's **unfinished** tasks in that project become unassigned (recorded in each task's
history, with the remover as actor); their DONE tasks keep them as assignee. This happens in the task service, before the
member is removed: if it cannot be reached the answer is `503 SERVICE_UNAVAILABLE` and the member stays, so the request can
simply be repeated.

---

## Tasks (implemented — Phase 5)

Access follows the task's project (the same rules as the project endpoints):

| Who | View task, comments, history; comment | Change status | Create, edit, assign, delete |
|---|---|---|---|
| ADMIN | every task | yes | yes |
| PROJECT_MANAGER with project role OWNER or MANAGER | yes | yes | yes |
| The task's assignee | yes | **yes** | **403** |
| Any other member | yes | **403** | **403** |
| Not a member of the project | **404** | **404** | **404** |

Tasks of an **archived** project are read-only: every write (including comments) returns **409**. They
are left out of `GET /api/tasks` unless the request filters by that `projectId`.

An assignee must be an **active member** of the task's project (400 otherwise). Deleting is a soft delete:
the task disappears from every endpoint (404) but its row and history are kept.

Task object:

```json
{
  "id": 41,
  "project": { "id": 7, "name": "Website relaunch" },
  "title": "Build login page", "description": "Form, validation and API call",
  "status": "IN_PROGRESS", "priority": "HIGH",
  "assignee": { "id": 12, "fullName": "Nila Shah" },
  "reporter": { "id": 3, "fullName": "Ravi Kumar" },
  "dueAt": "2027-01-15T18:29:59Z", "overdue": false, "completedAt": null,
  "createdAt": "2026-12-18T08:30:00Z", "updatedAt": "2026-12-18T09:10:00Z",
  "projectArchived": false,
  "canEdit": true, "canChangeStatus": true, "canComment": true
}
```

- `assignee` is null when unassigned. `dueAt` is a UTC instant; the web app stores the **end of the
  chosen day in the user's timezone** and shows it as that day.
- `overdue`: `dueAt` in the past and status not `DONE`. `completedAt` is set exactly while the status is
  `DONE` (cleared on reopening).
- `can*` flags are computed by the server for the caller; the UI uses them only to show controls.

### `POST /api/tasks` · project managers of that project, ADMIN

```json
{ "projectId": 7, "title": "Build login page", "description": "…", "assigneeUserId": 12,
  "status": "TODO", "priority": "HIGH", "dueAt": "2027-01-15T18:29:59Z" }
```

`projectId` and `title` (1–200 chars) are required; `description` ≤ 5000; `status` defaults to `TODO`,
`priority` to `MEDIUM`. 201 with `Location` and the task; the caller is the reporter. 404 if the project is
not visible, 403 for members who cannot manage it, 409 if it is archived, 400 for an ineligible assignee.

### `GET /api/tasks`

Query (all optional): `q` (title contains), `projectId`, `status`, `priority`,
`assignee` = `me` | `unassigned` | user ID, `dueFrom` / `dueTo` (ISO instants, `dueFrom ≤ dueAt < dueTo`),
`overdue=true`, `page`, `size` (1–100), `sort` = `dueAt|priority|status|title|createdAt|updatedAt` with
`,asc|desc`. Default sort: `dueAt` ascending, then priority (most urgent first). Tasks without a due date
always sort last. `priority` sorts by severity (LOW → URGENT) and `status` in workflow order
(TODO, IN_PROGRESS, IN_REVIEW, DONE, BLOCKED). A `projectId` the caller cannot see is **404**.

### `GET /api/tasks/{taskId}`

200 task; 404 if unknown, deleted or not visible.

### `PUT /api/tasks/{taskId}` · manage

Full replacement of `title`, `description`, `assigneeUserId`, `status` (required), `priority` (required),
`dueAt`; null clears an optional field. 200 task. Each changed field adds a history entry.

### `PATCH /api/tasks/{taskId}/status` · assignee or manage

`{ "status": "IN_REVIEW" }` → 200 task. Setting the current status again changes nothing.

### `DELETE /api/tasks/{taskId}` · manage

Soft delete. 204; afterwards 404.

### `GET /api/tasks/{taskId}/comments` · view

Oldest first: `[{ "id": 5, "author": { "id": 12, "fullName": "Nila Shah" }, "body": "Started", "createdAt": "…" }]`

### `POST /api/tasks/{taskId}/comments` · view (409 if the project is archived)

`{ "body": "Started on the form" }` (1–2000 chars, trimmed) → 201 with `Location` and the comment.

### `GET /api/tasks/{taskId}/history` · view

Oldest first:

```json
[{ "id": 9, "type": "STATUS_CHANGED", "actor": { "id": 12, "fullName": "Nila Shah" },
   "oldValue": "TODO", "newValue": "IN_PROGRESS", "createdAt": "…" }]
```

`type`: `CREATED`, `DETAILS_CHANGED` (title/description; no values), `STATUS_CHANGED`, `PRIORITY_CHANGED`,
`ASSIGNEE_CHANGED` (values are **names**, null = unassigned), `DUE_DATE_CHANGED` (ISO instants, null = none),
`DELETED`.

### `GET /api/tasks/progress?projectIds=1,2,3`

1–100 project IDs (400 otherwise). Returns, in the requested order, only the projects the caller can see:

```json
[{ "projectId": 7, "total": 12, "done": 5, "overdue": 2,
   "byStatus": { "TODO": 3, "IN_PROGRESS": 2, "IN_REVIEW": 1, "DONE": 5, "BLOCKED": 1 } }]
```

Deleted tasks are not counted. The counts are cached for up to 45 s and cleared by every change to the project's tasks; which
projects the caller can see is checked every time. Only `overdue` can lag, when a due time passes meanwhile.

---

## Dashboard (implemented — Phase 6)

### `GET /api/dashboard/summary?tz=Asia/Kolkata` · authenticated

Computed from the projects the caller can see: **ADMIN** — every live (not archived) project; everyone
else — live projects they are a member of. Archived projects and deleted tasks are never counted.
`tz` is the viewer's IANA time zone (default `UTC`; anything else that is not a valid zone → **400**). It
decides "today" and the activity buckets.

The answer is cached per user for up to 45 s and cleared by every change to a project the user sees, its members or its tasks, so
a refresh after a change shows the new figures. `generatedAt` is when they were computed. Which projects count is checked every
time. Within those 45 s only two things can lag: a due time that passes, and a changed or deactivated user account.

```json
{
  "generatedAt": "2026-12-18T10:00:00Z",
  "timeZone": "Asia/Kolkata",
  "kpis": {
    "activeProjects": 12,
    "utilizationRate": 0.78,
    "averageCompletionDays": 3.2,
    "atRiskProjects": 2
  },
  "overdueTasks": 9,
  "statusDistribution": [{ "status": "TODO", "count": 34 }, …],
  "priorityDistribution": [{ "priority": "LOW", "count": 4 }, …],
  "teamActivity": {
    "from": "2026-12-12",
    "to": "2026-12-18",
    "totalEvents": 152,
    "changeVsPreviousPeriod": 0.08,
    "cells": [{ "date": "2026-12-15", "hour": 9, "count": 4 }]
  },
  "teamWorkload": [
    { "userId": 11, "fullName": "…", "jobTitle": "Backend Developer", "active": true,
      "activeTasks": 19, "overdueTasks": 6, "status": "OVERLOADED" }
  ]
}
```

| Field | Definition |
|---|---|
| `activeProjects` | Visible live projects with status `ACTIVE` |
| `utilizationRate` | Active team members (active accounts that are members of a visible project) with at least one unfinished task ÷ all active team members, 0–1. **Null** when there are no active members; the UI shows "Unavailable" |
| `averageCompletionDays` | Mean days from task creation to completion, for tasks completed in the **last 30 days**, one decimal. **Null** when none were completed |
| `atRiskProjects` | `ACTIVE` projects that have an overdue task, or whose `endDate` is before today (in `tz`) |
| `overdueTasks` | Tasks not `DONE` whose `dueAt` has passed |
| `statusDistribution` | Task count per status; all 5 statuses in workflow order (`TODO` → `BLOCKED`), including zeros |
| `priorityDistribution` | Count of **unfinished** (not `DONE`) tasks per priority; all 4 priorities, `LOW` → `URGENT` |
| `teamActivity` | Task history entries (created, edited, assigned, status changed, …) plus comments, from local midnight 6 days ago to the end of today in `tz`. `cells` lists only non-empty (local date, hour) buckets |
| `teamActivity.changeVsPreviousPeriod` | `(this 7 days − previous 7 days) / previous`; **null** if the previous period had no activity |
| `teamWorkload` | Members of visible projects plus anyone holding an unfinished task in them, busiest first (status, then open tasks, then name), at most 10 rows. A deactivated account is listed (`active: false`) only while it still holds unfinished tasks |
| `teamWorkload.activeTasks` / `overdueTasks` | Unfinished / overdue tasks assigned to that person in the visible projects |
| `teamWorkload.status` | `OVERLOADED`: ≥ 10 open or ≥ 3 overdue · `HIGH`: ≥ 6 open or ≥ 1 overdue · `BALANCED`: ≥ 2 open · otherwise `LIGHT` |

---

## Notifications (implemented — Phase 6) · authenticated, always the caller's own

Served by notification-service. Created when a task changes, **after** the change is saved and in the background, so a new
notification can appear a moment after the task response. If the service is down the task change still succeeds and that
notification is lost (due-soon reminders are caught up by the next run). Nobody is notified about their own
action, deactivated accounts are skipped, and so are users who switched that type off (see preferences).

| Type | When | Who is told |
|---|---|---|
| `TASK_ASSIGNED` | A task is created with, or reassigned to, an assignee | The new assignee |
| `TASK_UNASSIGNED` | A task is reassigned or unassigned | The previous assignee |
| `TASK_STATUS_CHANGED` | The status changes (status endpoint or edit) | Assignee and reporter |
| `TASK_UPDATED` | Title/description, priority or due date changes (without reassignment) | The assignee |
| `TASK_COMMENTED` | A comment is added | Assignee and reporter |
| `TASK_DUE_SOON` | An unfinished, assigned task in a live project is due within 24 hours (checked every 15 min) | The assignee — once per task and due time |

Notification object:

```json
{
  "id": 501, "type": "TASK_ASSIGNED", "title": "Task assigned to you",
  "message": "Ravi Kumar assigned you “Build login page”.",
  "referenceType": "TASK", "referenceId": 41,
  "read": false, "createdAt": "2026-12-18T09:10:00Z"
}
```

### `GET /api/notifications?unread=false&page=0&size=20`
Newest first, paginated (`size` ≤ 100). `unread=true` lists only unread ones.

### `GET /api/notifications/unread-count`
`{ "count": 3 }` — the header badge polls this every 60 s while the tab is visible.

### `PATCH /api/notifications/{id}/read`
Marks one notification read (idempotent) and returns it. Another user's notification → **404**.

### `POST /api/notifications/read-all`
Marks all of the caller's notifications read: `{ "updated": 3 }`.

### `GET /api/notifications/preferences` (Phase 7)
All six types, in the order above, and whether the caller receives each:

```json
[{ "type": "TASK_ASSIGNED", "enabled": true, "optional": false },
 { "type": "TASK_COMMENTED", "enabled": false, "optional": true }, …]
```

`TASK_ASSIGNED` and `TASK_UNASSIGNED` are always on (`optional: false`).

### `PUT /api/notifications/preferences` (Phase 7)
```json
{ "preferences": [{ "type": "TASK_COMMENTED", "enabled": false }] }
```
Applies only the listed types (≤ 20 entries) and returns the full list as above. Switching off a type that is
not optional → **400** `Assignment notifications cannot be switched off.` Stored as rows in `notification_mutes`
(V7); no row means "on".

---

## Team members (implemented — Phase 7)

### `GET /api/team?q=&projectId=&page=0&size=20&sort=name,asc` · authenticated

Members of the projects the caller can see (ADMIN: every live project; others: live projects they belong to),
one row per person. `projectId` narrows to one of those projects (**404** if the caller cannot see it).
`q` matches name, email or job title (case-insensitive). `sort`: `name` (default), `openTasks` or `workload`,
each `,asc|desc`; ties by name. `size` 1–100. Someone outside every visible project is never listed.

```json
{
  "content": [{
    "userId": 4, "fullName": "Asha Rao", "email": "asha@example.com", "jobTitle": "Developer",
    "role": "EMPLOYEE", "active": true,
    "projects": [{ "id": 1, "name": "Website relaunch", "projectRole": "MEMBER" }],
    "openTasks": 7, "overdueTasks": 2, "workload": "HIGH"
  }],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`projects` lists only visible projects. `openTasks` / `overdueTasks` count unfinished / overdue tasks assigned
to the person in those projects (or the chosen one); `workload` uses the dashboard rule. Adding someone to
another project uses `POST /api/projects/{projectId}/members` (manage permission checked there).

---

## Analytics (implemented — Phase 7)

### `GET /api/analytics?from=2026-11-19&to=2026-12-18&tz=Asia/Kolkata&projectId=` · authenticated

Same project scope as the dashboard; `projectId` narrows to one visible project (**404** otherwise).
`from`/`to` are ISO calendar dates in `tz`, both inclusive. Missing `to` = today; missing `from` = 30 days
ending on `to`. `from` after `to`, a period over **366 days**, or a malformed date → **400**.

```json
{
  "generatedAt": "2026-12-18T10:00:00Z", "timeZone": "Asia/Kolkata",
  "from": "2026-11-19", "to": "2026-12-18", "granularity": "DAY",
  "totals": { "created": 42, "completed": 35, "open": 61, "overdue": 9 },
  "trend": [{ "start": "2026-11-19", "end": "2026-11-19", "created": 2, "completed": 1 }, …],
  "statusDistribution": [{ "status": "TODO", "count": 34 }, …],
  "priorityDistribution": [{ "priority": "LOW", "count": 4 }, …],
  "projects": [{
    "id": 1, "name": "Website relaunch", "status": "ACTIVE", "startDate": "2026-11-01", "endDate": null,
    "total": 20, "done": 8, "open": 12, "overdue": 2, "progress": 0.4,
    "createdInPeriod": 6, "completedInPeriod": 4
  }],
  "workload": [ /* as dashboard teamWorkload: the 10 busiest people */ ]
}
```

| Field | Definition |
|---|---|
| `granularity` | `DAY` for periods up to 92 days, otherwise `WEEK` (7-day buckets starting at `from`; the last may be shorter) |
| `trend` | Every bucket of the period, empty ones included. `created`: tasks created in it; `completed`: tasks whose current `completedAt` falls in it |
| `totals.created` / `completed` | Same counts over the whole period |
| `totals.open` / `overdue`, `statusDistribution`, `priorityDistribution` | Right now, as on the dashboard (priority counts unfinished tasks) |
| `projects` | Every project in scope, by name. `total`/`done`/`open`/`overdue` right now; `progress` = done ÷ total rounded to 3 decimals, **null** without tasks; `createdInPeriod`/`completedInPeriod` for the period |

---

## Reports (implemented — Phase 7) · ADMIN, PROJECT_MANAGER

**403** for `EMPLOYEE` (URL rule, `@PreAuthorize` and a service check). Scope and parameters as Analytics.

### `GET /api/reports/projects`
`{ generatedAt, timeZone, from, to, totals, projects }` — the Analytics fields of the same names.

### `GET /api/reports/projects.csv`
### `GET /api/reports/tasks.csv`

`200 text/csv; charset=UTF-8`, `Content-Disposition: attachment; filename="taskflow-{projects|tasks}_{from}_{to}.csv"`
(exposed to CORS clients), `Cache-Control: no-store`. RFC 4180: comma-separated, CRLF line ends, UTF-8 with
BOM (so Excel reads accents). Any cell starting with `=`, `+`, `-`, `@`, tab or CR is prefixed with `'` so
spreadsheets do not run it as a formula; cells with commas, quotes or line breaks are quoted.

- **projects.csv** columns: Project ID, Project, Status, Start date, End date, Created in period, Completed in
  period, Total tasks, Done, Open, Overdue, Progress %.
- **tasks.csv**: one row per task **open at some point in the period** (created before its end and not completed
  before its start), ordered by project then creation. Columns: Task ID, Project, Title, Status, Priority,
  Assignee, Reporter, Created, Due, Completed, Overdue now. Times are `yyyy-MM-dd HH:mm` in `tz`. More than
  10,000 matching tasks → **400** asking for a shorter period or a single project.

---

## Internal endpoints (implemented — Phase 8) · service token only

Called by the services on each other, never by the browser; the gateway does not route `/internal/**`.
`Authorization: Bearer <service token>` — HS256, signed with `INTERNAL_TOKEN_SECRET`, `aud` `taskflow-internal`,
`iss`/`sub` the calling service, valid 60 s. A missing, expired or user token gives `401`. Errors use the standard body.

### `POST /internal/users/lookup` · auth-service
Users by ID, active or not; unknown IDs are left out. Changes nothing (a POST only because the list can be long).
Contract and client: `auth.api.UserDirectory` / `HttpUserDirectory` in `taskflow-common`; larger lists are split into batches.

Request — `ids`: required, at most 500, no nulls (`400 VALIDATION_FAILED` otherwise):
```json
{ "ids": [2, 4] }
```
`200`:
```json
[
  { "id": 2, "fullName": "Pat Manager", "email": "pm@example.com", "jobTitle": null, "role": "PROJECT_MANAGER", "active": true }
]
```
If auth-service cannot answer, the calling service's request fails as a whole with `503 SERVICE_UNAVAILABLE` and changes nothing.

### `POST /internal/notifications/task-events` · notification-service
One task event; creates the notifications listed under [Notifications](#notifications-implemented--phase-6--authenticated-always-the-callers-own).
Contract and client: `notification.api.TaskEventReceiver` / `HttpTaskEventReceiver`. Not idempotent, so the client repeats it only when
the first attempt never arrived.

Request — `kind` (`ASSIGNED`, `UNASSIGNED`, `STATUS_CHANGED`, `UPDATED`, `COMMENTED`), `taskId`, `taskTitle`, `actorUserId` and
`reporterUserId` are required (`400` otherwise); the others depend on the kind and may be null:
```json
{
  "kind": "STATUS_CHANGED", "taskId": 12, "taskTitle": "Fix login", "actorUserId": 4,
  "assigneeUserId": 4, "previousAssigneeUserId": null, "reporterUserId": 2,
  "oldValue": "TODO", "newValue": "IN_PROGRESS", "changes": []
}
```
`204`. `503` when auth-service cannot be asked who to notify; then nothing is created.

### `GET /internal/tasks/due?from=…&to=…` · task-service
Assigned, unfinished tasks in live projects with `from ≤ dueAt < to`, soonest first, for due-soon reminders. Contract and
client: `task.api.DueTaskQuery` / `HttpDueTaskQuery`. `from`/`to`: ISO-8601 instants, at most 7 days apart (`400` otherwise).
```json
[ { "taskId": 12, "title": "Fix login", "assigneeUserId": 4, "dueAt": "2026-12-30T09:00:00Z" } ]
```

### `POST /internal/tasks/unassign` · task-service
Before a member is removed from a project: their unfinished tasks there become unassigned, recorded in each task's history with
`removedByUserId` as actor. Repeating it changes nothing more. Contract and client: `task.api.TaskAssignments` / `HttpTaskAssignments`.
```json
{ "projectId": 7, "userId": 4, "removedByUserId": 2 }
```
`204`; `400` if an ID is missing or not positive.

### `/internal/projects/**` · project-service
Project access checks and lookups. Contract and client: `project.api.ProjectDirectory` / `HttpProjectDirectory`. They change
nothing (POST only where an ID list is sent). `userId` and `role` are the signed-in user's, passed on by the calling service from
the validated access token. ID lists are `{ "projectIds": [7, 9] }`, at most 500 (the client splits longer ones); unknown projects
are left out of every list.

| Endpoint | Answer |
|---|---|
| `GET /{projectId}/access?manage=false&userId=4&role=EMPLOYEE` | `{ "id": 7, "name": "Website", "archived": false, "canManage": false }`. `404` if the user may not see it; with `manage=true` also `403` (not a manager) and `409` (archived) |
| `GET /visible-ids?userId=4&role=EMPLOYEE` | IDs of the live projects the user may see (all of them for ADMIN) |
| `GET /visible?userId=4&role=EMPLOYEE` | The same projects as `{ "id", "name", "status", "startDate", "endDate" }` |
| `POST /viewable?userId=4&role=EMPLOYEE` | Those among the given projects the user may see, archived ones included, in the form of `/access` |
| `GET /{projectId}/members/{userId}` | `true` or `false` |
| `POST /live-ids` | Those among the given projects that are not archived (no access check; for reminders) |
| `POST /memberships` | `[ { "projectId": 7, "userId": 4, "projectRole": "MEMBER" } ]` |

While project-service is down, task, dashboard, team, analytics and report requests answer `503`: access is never assumed.
