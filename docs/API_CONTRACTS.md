# TaskFlow — API Contracts

Frontend types live in `frontend/src/api/types.ts`. **Change both together.**
All endpoints are served under `/api` through the gateway. JSON uses camelCase. Timestamps are ISO-8601 UTC (`…Z`).

Status: endpoints marked **(planned)** are not implemented in the backend yet.
They are served by the dev-only demo adapter (`npm run dev:demo`) so the UI can be reviewed.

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

`fieldErrors` is present only for validation failures (400). `requestId` matches the `X-Request-Id`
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

Requests without a valid token get **401 before routing**, so an anonymous request to an unknown
path is 401, not 404.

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
| `GET /actuator/health` | public | `{"status":"UP"}` — no component details |
| `GET /actuator/health/liveness` | public | Liveness probe |
| `GET /actuator/health/readiness` | public | Readiness probe |

No other actuator endpoints are exposed. The gateway (Phase 8) and Nginx (Phase 12) must not
publish `/actuator/**` beyond health.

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
  Limits are per server instance (in memory) until Redis is added.

### `POST /api/auth/refresh` · public (cookie)

No body. Uses the `taskflow_refresh` cookie. 200: same body as login, plus a **new** refresh cookie.
401 (and a clearing `Set-Cookie`) if the cookie is missing, unknown, expired, revoked or reused, or the
account was deactivated. The frontend calls this on page load (to restore the session) and when a call
returns 401 (then retries the call once).

### `POST /api/auth/logout` · public (cookie)

No body. Revokes the cookie's sign-in session and clears the cookie. Always 204.

### `GET /api/auth/me` · authenticated

200: the `user` object above. 401 if the account has since been deactivated.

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
Task progress is added with tasks in Phase 5.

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

---

## Dashboard

### `GET /api/dashboard/summary` (planned — Phase 6) · authenticated

Scoped to the projects the caller can access (ADMIN: all projects). Cached per user (`dashboard:user:{userId}`, 30–60 s) from Phase 9.

```json
{
  "generatedAt": "2026-12-17T10:00:00Z",
  "kpis": {
    "activeProjects": 12,
    "utilizationRate": 0.78,
    "averageCompletionDays": 3.2,
    "atRiskProjects": 2
  },
  "overdueTasks": 9,
  "statusDistribution": [{ "status": "TODO", "count": 34 }],
  "priorityDistribution": [{ "priority": "HIGH", "count": 27 }],
  "teamActivity": {
    "from": "2026-12-11",
    "to": "2026-12-17",
    "totalEvents": 152,
    "changeVsPreviousPeriod": 0.08,
    "cells": [{ "date": "2026-12-15", "hour": 9, "count": 4 }]
  },
  "teamWorkload": [
    { "userId": 11, "fullName": "…", "jobTitle": "Backend Developer", "activeTasks": 19, "overdueTasks": 6, "status": "OVERLOADED" }
  ]
}
```

Field definitions (to be confirmed when the backend is built in Phase 6):

| Field | Definition |
|---|---|
| `activeProjects` | Accessible projects that are not archived/deleted |
| `utilizationRate` | Ratio 0–1. **Nullable** — definition to agree in Phase 6; UI shows "Unavailable" when null |
| `averageCompletionDays` | Mean days from task creation to `DONE`, last 30 days. Null if no completed tasks |
| `atRiskProjects` | Active projects with overdue tasks or past their end date |
| `overdueTasks` | Tasks not `DONE` with `dueAt` in the past |
| `statusDistribution` | Count of non-deleted tasks per status |
| `priorityDistribution` | Count of **open** (not `DONE`) tasks per priority |
| `teamActivity.cells` | Task events (created, status changed, commented) per local date and hour for the last 7 days. `date`/`hour` use the caller's timezone (sent as a request header or query parameter — decided in Phase 6) |
| `teamActivity.changeVsPreviousPeriod` | `(this period − previous) / previous`; null if the previous period had no events |
| `teamWorkload.status` | Derived from active and overdue counts; thresholds decided in Phase 6 |
