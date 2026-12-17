# TaskFlow — API Contracts

Frontend types live in `frontend/src/api/types.ts`. **Change both together.**
All endpoints are served under `/api` through the gateway. JSON uses camelCase. Timestamps are ISO-8601 UTC (`…Z`).

Status: endpoints marked **(planned)** are not implemented in the backend yet.
During Phase 1 they are served by the dev-only demo adapter (`npm run dev:demo`).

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
| `UNAUTHORIZED` | 401 | (Phase 3) missing, invalid or expired token |
| `FORBIDDEN` | 403 | Authenticated but not allowed |
| `NOT_FOUND` | 404 | Unknown path or resource |
| `METHOD_NOT_ALLOWED` | 405 | Wrong HTTP method |
| `CONFLICT` | 409 | Duplicate / constraint violation / concurrent modification |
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

## Auth

### `POST /api/auth/login` (planned — Phase 3) · public

Request:

```json
{ "email": "employee@example.com", "password": "…" }
```

200:

```json
{
  "accessToken": "<JWT>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "user": { "id": 104, "fullName": "Alex Employee", "email": "employee@example.com", "role": "EMPLOYEE" }
}
```

401 for unknown email **and** for wrong password, with the same generic message.
The frontend keeps the access token in memory only.

### `GET /api/auth/me` (planned — Phase 3) · authenticated

200: the `user` object above.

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
