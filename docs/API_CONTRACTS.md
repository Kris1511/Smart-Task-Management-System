# TaskFlow — API Contracts

Frontend types live in `frontend/src/api/types.ts`. **Change both together.**
All endpoints are served under `/api` through the gateway. JSON uses camelCase. Timestamps are ISO-8601 UTC (`…Z`).

Everything described here is implemented; what a later phase will add is marked with that phase. Which service answers which
path: [Gateway](#gateway). How the services depend on each other: [README](../README.md#architecture).

**To read and try out in the browser:** `/api/docs` on the gateway, for example http://localhost:8080/api/docs. It lists every public
endpoint with its fields, an example and the possible errors, straight from the code. Get a token with *POST /api/auth/login*, press
*Authorize* and paste the `accessToken`. The page is on in development and off (`404`) everywhere else, unless `API_DOCS_ENABLED=true` is
set. This document explains the rules behind it.

**Authentication.** Every endpoint requires `Authorization: Bearer <accessToken>` unless marked *public*
(default-deny). Public: `POST /api/auth/login`, `/login/code`, `/login/code/resend`, `/refresh`, `/logout`, `/password/forgot`,
`/password/reset`, and `GET /actuator/health/**`. Do not send an access token with these: one that has expired is refused here too.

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
| `WRONG_CODE` | 400 | The two-factor code is wrong; it can be tried again (A4) |
| `CODE_EXPIRED` | 400 | No code helps any more: too old, or wrong too often. Start again (A4) |
| `INVALID_RESET_LINK` | 400 | The link for a new password was used, is too old or was never valid (A4) |
| `UNAUTHORIZED` | 401 | Missing, invalid or expired token; the token of a session that has ended; bad sign-in credentials; expired session |
| `FORBIDDEN` | 403 | Authenticated but not allowed |
| `NOT_FOUND` | 404 | Unknown path or resource |
| `METHOD_NOT_ALLOWED` | 405 | Wrong HTTP method |
| `CONFLICT` | 409 | Duplicate / constraint violation / concurrent modification |
| `WAITING_FOR_TASKS` | 409 | A task cannot be done because it waits for others. Managers may repeat the request with `overrideDependencies: true` |
| `EMAIL_NOT_SET_UP` | 409 | This needs an email, and no mail server is set up (A4) |
| `FILE_TOO_LARGE` | 413 | An uploaded file is larger than 10 MB |
| `TOO_MANY_REQUESTS` | 429 | Too many failed sign-ins or too many requests, see [Limits](#limits-implemented--a3); the `Retry-After` header gives the seconds to wait |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Body not `application/json` (for files: not `multipart/form-data`) |
| `INTERNAL_ERROR` | 500 | Unexpected error — details only in server logs, found via `requestId` |
| `SERVICE_UNAVAILABLE` | 503 | A TaskFlow service the request needs is not available. The request did not complete; try again shortly |
| `GATEWAY_TIMEOUT` | 504 | The service got the request but did not answer the gateway within 30 s, or dropped the connection. A change may have been saved: check before repeating it |
| `INSUFFICIENT_STORAGE` | 507 | The server has no room for more files. Everything else works; an administrator has to act |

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
| 413 | Uploaded file too large |
| 429 | Too many failed sign-ins or requests |
| 503, 504 | A service is unavailable / did not answer in time |
| 507 | No room for more files |

### Gateway

The gateway on port 8080 is the only entry point. It holds no secrets and makes no access decisions: it passes
`Authorization` and cookies on, and each service validates the token itself.

| Path | Service |
|---|---|
| `/api/auth/**`, `/api/users/**`, `/api/directory/**` | auth-service |
| `/api/projects/**` | project-service |
| `/api/tasks/**`, `/api/dashboard/**`, `/api/team/**`, `/api/analytics/**`, `/api/reports/**` | task-service |
| `/api/notifications/**` | notification-service; `/api/notifications/live` is a [WebSocket](#live-updates-implemented--a2) |
| `/api/audit/**`, `/api/system/**` (A3) | notification-service |
| `/api/docs/**` (A3) | the gateway's page about the API; the descriptions come from the services. `404` when it is switched off |
| `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` | the gateway's own health |
| anything else, including `/internal/**` | `404`, with or without a token; no service is asked |

- Paths may contain only letters, digits and `- _ ~ .`: encoded characters, `;`, `//` and segments starting with a dot
  get `400` (`BAD_REQUEST`). User input belongs in the query string or the body.
- Each request is sent once; the gateway never repeats one.
- `X-Request-Id` is set here and shared by every service the request reaches. `X-Forwarded-*` and `Forwarded` from the
  client are dropped; services get the client address the gateway saw in `X-Forwarded-For`.
- Cross-origin rules (`CORS_ALLOWED_ORIGINS`, exact origins) are applied here only. A request from another origin gets `403`.
- Under a routed path, a request without a valid token gets `401` even if the exact path does not exist.

### Limits (implemented — A3)

Whoever sends more than this gets `429` with `Retry-After`. The numbers are per minute, can be changed with the setting in the last
column, and `0` means no limit. `RATE_LIMITS_ENABLED=false` switches all of them off.

| Counts | Requests | Per minute | Setting |
|---|---|---|---|
| per address, in the gateway | `POST /api/auth/login`, `/login/code`, `/login/code/resend` | 30 | `RATE_LIMIT_SIGN_IN` |
| | `POST /api/auth/password/forgot`, `/password/reset` | 10 | `RATE_LIMIT_PASSWORD_RESET` |
| | `POST /api/auth/refresh`, `/logout` | 120 | `RATE_LIMIT_SESSION` |
| | everything under `/api` | 3000 | `RATE_LIMIT_PER_ADDRESS` |
| per signed-in user, over all services | every `POST`, `PUT`, `PATCH`, `DELETE` | 300 | `RATE_LIMIT_WRITES` |
| | file uploads | 30 | `RATE_LIMIT_UPLOADS` |
| | downloads of reports and of the audit log | 20 | `RATE_LIMIT_EXPORTS` |
| | changing one's own or somebody else's password, turning two-factor sign-in on or off | 10 | `RATE_LIMIT_PASSWORDS` |

On top of this, **failed** sign-ins block an email address after 5 and a network address after 20, for up to 15 minutes; wrong two-factor codes count
too. A person gets at most 10 codes per hour without using one, and for an address 3 links for a new password can be requested in 15 minutes. The counters are in
Redis, so several gateways or services count together. Without Redis nothing is blocked by mistake and nothing is unlimited: each
instance then counts for itself.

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
| RecurrenceFrequency | `DAILY`, `WEEKLY`, `MONTHLY` |
| RecurringTaskStatus | `ACTIVE`, `PAUSED`, `ENDED` |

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

## Auth (implemented — Phase 3, extended in A4)

Tokens:

- **Access token** — HS256 JWT, 15 minutes (`JWT_ACCESS_TOKEN_TTL_SECONDS`). Claims: `iss`, `aud`
  (`taskflow-api`), `sub` (user ID), `role`, `sid` (the session, A4), `iat`, `exp`, `jti`. Returned in the response body; the
  frontend keeps it **in memory only**. When a session ends (sign-out, ended from another device, new password, an administrator),
  **every service refuses its tokens at once** (A4). The list of ended sessions is in Redis; without Redis such a token works until
  it expires.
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
    "jobTitle": "Frontend developer", "active": true, "twoFactorEnabled": false,
    "createdAt": "2026-12-01T09:00:00Z", "updatedAt": "2026-12-01T09:00:00Z"
  }
}
```

**202** if the account has two-factor sign-in (A4). Nobody is signed in yet, and there is no cookie; a code is on its way by email:

```json
{ "challenge": "<random value>", "expiresIn": 600, "resendIn": 60, "resendsLeft": 3 }
```

- Email is matched case-insensitively.
- **401 `Invalid email or password.`** for an unknown email, a wrong password **and** a deactivated
  account — same body, similar timing.
- 400 `VALIDATION_FAILED` for a malformed email or empty password.
- **429** after 5 failed attempts for one email, or 20 from one IP, within 15 minutes (`Retry-After`).
  Counted in Redis over all instances (A3), see [Limits](#limits-implemented--a3).
- **409 `EMAIL_NOT_SET_UP`** if a code is needed but no mail server is set up any more. Only after the right password.

### `POST /api/auth/login/code` · public (A4)

```json
{ "challenge": "<from the 202 answer>", "code": "123456" }
```

200: the same as a login without a code, with the cookie. A code is valid for 10 minutes and works once.

- **400 `WRONG_CODE`** with `fieldErrors[0].field = "code"`. After 5 wrong codes, or 10 minutes: **400 `CODE_EXPIRED`**; start again with the password.
- Wrong codes count as failed sign-ins, so **429** is possible, also over several attempts.

### `POST /api/auth/login/code/resend` · public (A4)

`{ "challenge": "…" }` → 200 with the same body as the 202 above. The challenge stays, the earlier code is worthless. **429** in the first 60 seconds
after the last code. Three times at most; after that **400 `CODE_EXPIRED`**, although the last code still works.

### `POST /api/auth/password/forgot` · public (A4)

`{ "email": "…" }` → **202**, always the same, whether there is an account or not. If an active account has this address, it gets an email with
a link: `<APP_URL>/reset-password#token=…`. The part after `#` is never sent to a server by the browser.

- 409 `EMAIL_NOT_SET_UP`, for every address, if no mail server is set up: then only an administrator can set a new password.
- 429 after 3 requests for the same address within 15 minutes, whether it has an account or not.

### `POST /api/auth/password/reset` · public (A4)

`{ "token": "<from the link>", "password": "…" }` → 204. Ends all sessions of the person and makes every other link worthless. Two-factor sign-in
stays on, and nobody is signed in by this.

- 400 `INVALID_RESET_LINK`: a link works once, for 30 minutes.
- 400 with `fieldErrors[0].field = "password"` if the password breaks the policy (as for `/me/password`). The link still works afterwards.

### `POST /api/auth/refresh` · public (cookie)

No body. Uses the `taskflow_refresh` cookie. 200: same body as login, plus a **new** refresh cookie.
401 (and a clearing `Set-Cookie`) if the cookie is missing, unknown, expired, revoked or reused, or the
account was deactivated. The frontend calls this on page load (to restore the session) and when a call
returns 401 (then retries the call once).

### `POST /api/auth/logout` · public (cookie)

No body. Revokes the cookie's sign-in session and clears the cookie. Always 204. Access tokens of the session are refused from then on (A4).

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

The person gets an email saying that the password was changed, if emails are set up (A4).

### Two-factor sign-in · authenticated (A4)

| Request | Answer |
|---|---|
| `POST /api/auth/me/two-factor/code` | 200 with a challenge, as above; the code comes by email. 409 if it is on already, 409 `EMAIL_NOT_SET_UP` without a mail server |
| `POST /api/auth/me/two-factor/code/resend` `{ "challenge" }` | 200, with the same rules as when signing in |
| `PUT /api/auth/me/two-factor` `{ "challenge", "code" }` | 200 with the `user`, now with `twoFactorEnabled: true`. 400 `WRONG_CODE` or `CODE_EXPIRED` |
| `POST /api/auth/me/two-factor/disable` `{ "password" }` | 200 with the `user`. 400 with `fieldErrors[0].field = "password"` for a wrong password, which counts as a failed sign-in |

It is turned on only with a code that has arrived, so nobody locks themselves out with an address that gets no emails.

### `GET /api/auth/me/sessions` · authenticated (A4)

Where the person is signed in, the session that asks first:

```json
[{ "id": "8d0c…", "device": "Firefox on Windows", "ipAddress": "203.0.113.7", "signedInAt": "2026-12-31T08:00:00Z",
   "lastActiveAt": "2026-12-31T09:10:00Z", "current": true }]
```

`device` is what the browser says about itself, so it is a hint and no proof. `lastActiveAt` is exact to about 15 minutes. `device`, `ipAddress` and
`signedInAt` are `null` if they are not known, for example for sessions from before A4.

### `DELETE /api/auth/me/sessions/{id}` · `DELETE /api/auth/me/sessions` · authenticated (A4)

Ends one session, or all but the one that asks. 204. 404 if the person has no such session, also if it belongs to somebody else.

### `GET /api/auth/me/sign-ins?page=0&size=20` · authenticated (A4)

Attempts to sign in to one's own account, newest first, `size` ≤ 100. Kept for 180 days (`SIGN_IN_HISTORY_DAYS`).

```json
{ "id": 91, "occurredAt": "2026-12-31T08:00:00Z", "result": "SIGNED_IN", "ipAddress": "203.0.113.7",
  "device": "Firefox on Windows", "endedAt": null, "endReason": null, "current": true }
```

| `result` | |
|---|---|
| `SIGNED_IN` | A session began |
| `WRONG_PASSWORD`, `ACCOUNT_INACTIVE` | No session |
| `CODE_NOT_ENTERED`, `WRONG_CODE` | The password was right, but not the code. If it was not the person themselves, somebody else knows the password |

`endReason`: `LOGOUT`, `ENDED_BY_USER` (from another device), `PASSWORD_CHANGED`, `ADMIN`, `REUSE_DETECTED`. A session that just expires has none.
Attempts with an address without an account are not listed anywhere, because they belong to nobody; the audit log counts them.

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
Changing a role or deactivating ends all sessions of the user at once (A4; without Redis, access tokens already issued work until they
expire, 15 minutes at most).

### `POST /api/users/{id}/password`

`{ "password": "…" }` → 204. Same password rules as create. Signs the user out of every session. Two-factor sign-in stays on.

### `DELETE /api/users/{id}/two-factor` (A4)

For somebody who cannot get codes any more. 200 `user`; the password alone is enough from then on. The person gets an email about it.

### `GET /api/users/{id}/sign-ins?page=0&size=20` (A4)

The sign-in history of one account, as in `GET /api/auth/me/sign-ins`.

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
  "createdAt": "2026-12-18T08:30:00Z", "updatedAt": "2026-12-18T08:30:00Z", "version": 2
}
```

`startDate` / `endDate` are calendar dates (`YYYY-MM-DD`, no time zone). `myRole` is null for an admin who
is not a member. `canManage` is computed by the server; the UI uses it only to show or hide controls.
Task progress comes from the task service: `GET /api/tasks/progress` (below). `memberCount` and `owner.fullName` may come from a
short-lived cache ([README](../README.md#cache)): membership changes show at once, a changed owner name within 2 minutes.
`version` grows with every change of the project itself. Send it back when saving a form, so that a change made meanwhile is not
overwritten. Files of a project: [Files](#files-implemented--a2).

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
an optional field. 200 project. `version` (optional): the one the form was opened with. **409** `CONFLICT` if somebody changed
the project since; nothing is saved.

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

## Tasks (implemented — Phase 5, extended in A1 and A2)

Access follows the task's project (the same rules as the project endpoints):

| Who | View task, comments, history, files; comment; add files | Change status | Create, edit, assign, delete |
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
  "dueAt": "2027-01-15T18:29:59Z", "overdue": false,
  "estimatedMinutes": 240, "openDependencies": 1, "recurringTaskId": null,
  "completedAt": null,
  "createdAt": "2026-12-18T08:30:00Z", "updatedAt": "2026-12-18T09:10:00Z", "version": 3,
  "projectArchived": false,
  "canEdit": true, "canChangeStatus": true, "allowedStatuses": ["TODO", "IN_REVIEW", "DONE", "BLOCKED"],
  "canComment": true
}
```

- `assignee` is null when unassigned. `dueAt` is a UTC instant; the web app stores the **end of the
  chosen day in the user's timezone** and shows it as that day.
- `overdue`: `dueAt` in the past and status not `DONE`. `completedAt` is set exactly while the status is
  `DONE` (cleared on reopening).
- `can*` flags are computed by the server for the caller; the UI uses them only to show controls.
- `estimatedMinutes`: 1–60000 or null. `recurringTaskId`: the [recurring task](#recurring-tasks-implemented--a1) that created
  it, or null. `openDependencies`: how many unfinished tasks it waits for (see
  [Dependencies](#dependencies-implemented--a1)); 0 once it is done itself.
- `allowedStatuses`: what the caller may change the status to; empty if they may not. A `BLOCKED` task cannot become `DONE`, nor
  a `DONE` one `BLOCKED`, without a step in between; every other change is allowed.
- `version` grows with every change. Send it back when saving a form, so that a change made meanwhile is not overwritten.

### `POST /api/tasks` · project managers of that project, ADMIN

```json
{ "projectId": 7, "title": "Build login page", "description": "…", "assigneeUserId": 12,
  "status": "TODO", "priority": "HIGH", "dueAt": "2027-01-15T18:29:59Z", "estimatedMinutes": 240 }
```

`projectId` and `title` (1–200 chars) are required; `description` ≤ 5000; `status` defaults to `TODO`,
`priority` to `MEDIUM`. 201 with `Location` and the task; the caller is the reporter. 404 if the project is
not visible, 403 for members who cannot manage it, 409 if it is archived, 400 for an ineligible assignee.

### `GET /api/tasks`

Query (all optional): `q` (title contains), `projectId`, `status`, `priority`,
`assignee` = `me` | `unassigned` | user ID, `dueFrom` / `dueTo` (ISO instants, `dueFrom ≤ dueAt < dueTo`),
`overdue=true`, `open=true` (everything but `DONE`), `page`, `size` (1–100), `sort` = `dueAt|priority|status|title|createdAt|updatedAt` with
`,asc|desc`. Default sort: `dueAt` ascending, then priority (most urgent first). Tasks without a due date
always sort last. `priority` sorts by severity (LOW → URGENT) and `status` in workflow order
(TODO, IN_PROGRESS, IN_REVIEW, DONE, BLOCKED). A `projectId` the caller cannot see is **404**.

### `GET /api/tasks/{taskId}`

200 task; 404 if unknown, deleted or not visible.

### `PUT /api/tasks/{taskId}` · manage

Full replacement of `title`, `description`, `assigneeUserId`, `status` (required), `priority` (required),
`dueAt`, `estimatedMinutes`; null clears an optional field. 200 task. Each changed field adds a history entry.

- `version` (optional): the one the form was opened with. **409** `CONFLICT` if somebody changed the task since; nothing is saved.
- `overrideDependencies` (optional): as for the status below.

### `PATCH /api/tasks/{taskId}/status` · assignee or manage

`{ "status": "IN_REVIEW" }` → 200 task. Setting the current status again changes nothing. **409** `CONFLICT` for a change that is
not in `allowedStatuses`.

`DONE` while the task waits for unfinished ones: **409** `WAITING_FOR_TASKS`. Managers may send `"overrideDependencies": true` to do
it anyway, which the history records; from anybody else that is **403**.

### `DELETE /api/tasks/{taskId}` · manage

Soft delete. 204; afterwards 404.

### `POST /api/tasks/reassign` · manage (A2)

`{ "taskIds": [41, 42], "assigneeUserId": 12 }` (1–50 tasks) gives unfinished tasks to another person. All of them move or none.
200 with the tasks as they are now. The new assignee must be an active member of every project involved (400). 404 if one of the tasks
is not visible, 403 if the caller does not manage one of the projects, 409 if a task is done, a project archived, or a task was changed at
the same moment. Previous and new assignees are notified as after a single change.

### `GET /api/tasks/{taskId}/comments` · view

Oldest first, without deleted ones:

```json
[{ "id": 5, "author": { "id": 12, "fullName": "Nila Shah" }, "body": "@Ravi Kumar the form is ready",
   "createdAt": "2026-12-18T09:10:00Z", "editedAt": null,
   "mentions": [{ "userId": 3, "name": "Ravi Kumar" }], "canEdit": true, "canDelete": true }]
```

- **Mentions** are written as `@Full Name`. The server finds them itself among the project's active members; capital letters do not
  matter. `name` is what stands after the `@` in the text. Mentioned people get a `TASK_MENTIONED` notification.
- `editedAt`: when the present text was written, if it is not the first one.

### `POST /api/tasks/{taskId}/comments` · view (409 if the project is archived)

`{ "body": "Started on the form" }` (1–2000 chars, trimmed) → 201 with `Location` and the comment.

### `PUT /api/tasks/{taskId}/comments/{commentId}` · author (A2)

`{ "body": "…" }` → 200 with the comment. The previous text is kept and can be read by everybody who sees the task. People who are newly
mentioned are told. 403 for everybody else, managers included.

### `DELETE /api/tasks/{taskId}/comments/{commentId}` · author or manage (A2)

204. Nobody can read the text or its earlier versions afterwards; the task's history says that a comment was deleted, by whom and
whose it was.

### `GET /api/tasks/{taskId}/comments/{commentId}/versions` · view (A2)

The texts before the present one, newest first: `[{ "body": "Startd", "writtenAt": "2026-12-18T09:10:00Z" }]`. 404 for a deleted comment.

### `GET /api/tasks/{taskId}/history` · view

Oldest first:

```json
[{ "id": 9, "type": "STATUS_CHANGED", "actor": { "id": 12, "fullName": "Nila Shah" },
   "oldValue": "TODO", "newValue": "IN_PROGRESS", "createdAt": "…" }]
```

`type`: `CREATED`, `DETAILS_CHANGED` (title/description; no values), `STATUS_CHANGED`, `PRIORITY_CHANGED`,
`ASSIGNEE_CHANGED` (values are **names**, null = unassigned), `DUE_DATE_CHANGED` (ISO instants, null = none),
`ESTIMATE_CHANGED` (minutes, null = none), `DEPENDENCY_ADDED` (`newValue` = title of the other task), `DEPENDENCY_REMOVED`
(`oldValue` = title), `DEPENDENCY_OVERRIDDEN` (`newValue` = titles it was waiting for), `COMMENT_DELETED` (`newValue` = name of its
author), `ATTACHMENT_ADDED` (`newValue` = file name), `ATTACHMENT_REPLACED` (both names), `ATTACHMENT_DELETED` (`oldValue` = file name),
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

## Files (implemented — A2)

Files belong to a task or a project. The endpoints are the same for both: `{item}` stands for `tasks/{taskId}` or `projects/{projectId}`.

| Who | List, download, add | Replace, delete |
|---|---|---|
| Everybody who can see the task or project | yes | the files they uploaded themselves |
| The project's managers, ADMIN | yes | every file |
| Everybody else | **404** | **404** |

While the project is archived files can only be listed and downloaded (**409** otherwise).

**Allowed:** PDF, DOC, DOCX, XLS, XLSX, PNG and JPG (also `.jpeg`), up to 10 MB each and 50 per task or project. The server looks at the ending
**and** the content; the type the browser claims does not count. The content is stored in a folder of the service under a random name,
never in MySQL.

File object:

```json
{ "id": 8, "fileName": "Outline.pdf", "type": "PDF", "size": 48213,
  "uploadedBy": { "id": 12, "fullName": "Nila Shah" }, "uploadedAt": "2026-12-30T10:00:00Z", "canChange": true }
```

| Endpoint | Does |
|---|---|
| `GET /api/{item}/attachments` | All files, newest first |
| `POST /api/{item}/attachments` | Adds one. `multipart/form-data` with the part `file`. 201 with the file |
| `PUT /api/{item}/attachments/{id}` | Replaces it with another, sent in the same way. 200. The file then belongs to the person who replaced it; the old content is deleted |
| `DELETE /api/{item}/attachments/{id}` | 204. The content is deleted; the database keeps that there was a file and who deleted it |
| `GET /api/{item}/attachments/{id}/content` | The content, always as a download (`Content-Disposition: attachment`), never shown as a page. Needs the token like everything else, so a plain link does not work |

Errors: **400** wrong kind of file, content that does not fit the ending, empty file, name without an ending; **409** 50 files are there
already; **413** `FILE_TOO_LARGE`; **507** `INSUFFICIENT_STORAGE` when less than 500 MB would be left on the disk. Adding, replacing and
deleting a file of a task is recorded in the task's history.

---

## Dependencies (implemented — A1)

"Task B waits for task A": A must be done before B can be. Both belong to the same project. Everybody who sees the task sees its
dependencies; managers of the project change them. Tasks of an archived project: **409** for every change.

### `GET /api/tasks/{taskId}/dependencies` · view

```json
{ "waitsFor": [{ "id": 40, "title": "Design", "status": "IN_REVIEW", "assignee": { "id": 12, "fullName": "Nila Shah" }, "dueAt": null }],
  "neededBy": [] }
```

Deleted tasks are left out, and nothing waits for them any more.

### `POST /api/tasks/{taskId}/dependencies` · manage

`{ "predecessorTaskId": 40 }` → 201 with the same body as `GET`.

- **400** the task itself, a task of another project (or one that does not exist), or more than 50
- **409** it already waits for that task; the two would wait for each other, directly or through others; or the task is `DONE`

### `DELETE /api/tasks/{taskId}/dependencies/{predecessorTaskId}` · manage

204; 404 if there is no such dependency.

---

## Recurring tasks (implemented — A1)

A rule that creates a task again and again. Everybody in the project sees it; its managers change it. Dates are calendar dates
(`YYYY-MM-DD`) in the rule's own `timeZone`.

```json
{
  "id": 5, "project": { "id": 7, "name": "Website relaunch" },
  "title": "Weekly report", "description": null, "assignee": { "id": 12, "fullName": "Nila Shah" },
  "priority": "MEDIUM", "estimatedMinutes": 60,
  "frequency": "WEEKLY", "interval": 2, "startDate": "2027-01-04", "endDate": null,
  "timeZone": "Asia/Kolkata", "createDaysBefore": 1,
  "status": "ACTIVE", "nextDate": "2027-01-18", "nextRunAt": "2027-01-16T18:30:00Z",
  "createdBy": { "id": 3, "fullName": "Ravi Kumar" }, "version": 2, "canEdit": true
}
```

- The dates are `startDate`, `startDate + interval`, `startDate + 2 × interval`, … days, weeks or months. They are always counted from
  the start: monthly from 31 January is 28 February, then 31 March.
- Each task is due at the end of its date and is created `createDaysBefore` days earlier, at 00:00 in `timeZone`, at most about a
  minute late. The creator of the rule is its reporter. One date never gets two tasks.
- After an interruption of the service only the latest missed date gets its task, not all of them.
- An assignee who is no longer an active member is left out. Rules of archived projects wait until the project is restored.
- `nextDate` and `nextRunAt` are null while the rule is paused and after its end.

### `GET /api/tasks/recurring?projectId=&includeEnded=false&page=0&size=20`

Page, sorted by title. Without `projectId`: all live projects the caller can see. 404 for a project that is not visible.

### `GET /api/tasks/recurring/{id}` · view

### `POST /api/tasks/recurring` · manage

```json
{ "projectId": 7, "title": "Weekly report", "description": null, "assigneeUserId": 12, "priority": "MEDIUM", "estimatedMinutes": 60,
  "frequency": "WEEKLY", "interval": 2, "startDate": "2027-01-04", "endDate": null, "timeZone": "Asia/Kolkata", "createDaysBefore": 1 }
```

`projectId`, `title`, `frequency`, `startDate` (not in the past) and `timeZone` (an IANA name) are required; `priority` defaults to
`MEDIUM`, `interval` (1–365) to 1, `createDaysBefore` (0–30) to 0. The other fields follow the rules for tasks. 201 with `Location` and
the rule. If the first task is due to be created already, it exists when the answer arrives.

### `PUT /api/tasks/recurring/{id}` · manage

Same body plus the optional `version` (**409** if somebody changed the rule since); replaces everything except the project. Tasks that
exist stay as they are. 409 once the rule has ended; 400 (`endDate`) if no date is left.

### `POST /api/tasks/recurring/{id}/pause` · `/resume` · `/end` · manage

200 rule. Resuming continues with the next date from today on. Ending is for good (409 afterwards); the tasks it created stay.

---

## Time tracking (implemented — A1)

People record their own time on tasks whose status they may change: the assignee and the project's managers. Everybody who sees a
task sees its total; single entries only the person and the managers. A person's entries never overlap, and at most one timer
runs per person.

Entry:

```json
{ "id": 90, "task": { "id": 41, "title": "Build login page", "project": { "id": 7, "name": "Website relaunch" } },
  "person": { "id": 12, "fullName": "Nila Shah" }, "startedAt": "2026-12-30T08:00:00Z", "endedAt": "2026-12-30T09:30:00Z", "seconds": 5400,
  "manual": false, "note": null, "canEdit": true, "canDelete": true }
```

`endedAt` and `seconds` are null while the timer runs. `task` is null if it was deleted or the caller can no longer see it.
`manual`: entered or corrected by hand.

| Endpoint | What it does |
|---|---|
| `GET /api/tasks/{taskId}/time` · view | `{ estimatedMinutes, trackedSeconds, entries, canTrack }`. `trackedSeconds` is everybody's finished time; `entries` newest first |
| `POST /api/tasks/{taskId}/time` | `{ startedAt, endedAt, note }` (note ≤ 255) → 201 entry. 400 if the end is not after the start or in the future, for more than 24 h, or for a start more than a year ago; 409 if it overlaps another entry of the caller |
| `PUT /api/tasks/time/{entryId}` | The same body and rules → 200. One's own finished entries only, otherwise 404 |
| `DELETE /api/tasks/time/{entryId}` | 204. One's own entries, and all entries in projects the caller manages, otherwise 404 |
| `GET /api/tasks/time/mine?from=…&to=…` | The caller's entries that start in `from ≤ startedAt < to` (ISO instants, at most 35 days apart): `{ from, to, trackedSeconds, entries }` |
| `GET /api/tasks/timer` | 200 with the running entry, or 204 |
| `POST /api/tasks/{taskId}/timer` | Starts the timer → 201 entry. 409 if one is running, on this or any other task |
| `POST /api/tasks/timer/stop` | 200 with the finished entry; 409 if none is running. Works even if the task was deleted or is no longer visible |

Recording time on a task: 403 for other members, 409 if the project is archived.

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

### `GET /api/dashboard/insights?tz=Asia/Kolkata` · authenticated (A5)

The other widgets of the dashboard: deadlines, trends, workload, risks and effort. Same projects, `tz` and cache as the summary, and the same
definitions of overdue, at risk and workload, so both answers show the same numbers. Newly **recorded time** does not clear the cache;
it shows after 45 s at the latest.

```json
{
  "generatedAt": "2026-12-18T10:00:00Z", "timeZone": "Asia/Kolkata",
  "myTasks": { "total": 3, "overdue": 1, "tasks": [
    { "id": 41, "title": "Build login page", "projectId": 7, "projectName": "Website relaunch",
      "assigneeUserId": 12, "assigneeName": "Nila Shah", "status": "TODO", "priority": "HIGH",
      "dueAt": "2026-12-17T18:29:59Z", "overdue": true }, …] },
  "upcoming": { /* like myTasks */ },
  "overdue": { /* like myTasks */ },
  "weeks": [{ "start": "2026-10-26", "end": "2026-11-01", "created": 12, "completed": 9 }, …],
  "months": [{ "start": "2026-07-01", "end": "2026-07-31", "created": 40, "completed": 38 }, …],
  "workload": [{ "status": "LIGHT", "people": 4 }, …],
  "risks": { "total": 2, "projects": [
    { "id": 7, "name": "Website relaunch", "endDate": "2026-12-01", "endDatePassed": true, "overdueTasks": 3, "blockedTasks": 1,
      "openTasks": 9, "progress": 0.4 }] },
  "effort": {
    "total": { "tasks": 6, "estimatedMinutes": 1200, "trackedSeconds": 79200, "tasksLeftOut": 2 },
    "projects": [{ "id": 7, "name": "Website relaunch", "tasks": 6, "estimatedMinutes": 1200, "trackedSeconds": 79200 }] }
}
```

| Field | Definition |
|---|---|
| `myTasks`, `upcoming`, `overdue` | Unfinished tasks by due date. `total` and `overdue` count all of them, `tasks` has the first 5 |
| `myTasks` | Assigned to the caller and due by the end of today, overdue ones included |
| `upcoming` | Due from now until the end of the sixth day after today |
| `weeks`, `months` | The last 8 weeks (from Monday) and 6 months; the running one ends today. Counted like the `trend` of Analytics |
| `workload` | How many people have which workload; all 4 levels, zeros included. Unlike `teamWorkload` it counts everybody |
| `risks` | The projects that `atRiskProjects` counts, most overdue tasks first; `projects` has the first 5 |
| `effort` | Tasks completed in the last 30 days that have both an estimate and recorded time; the other completed ones are `tasksLeftOut`. `projects` has the 5 with the largest estimates |

---

## Notifications (implemented — Phase 6, extended in A2) · authenticated, always the caller's own

Served by notification-service. Created when a task changes, **after** the change is saved and in the background, so a new
notification can appear a moment after the task response. If the service is down the task change still succeeds, and the notification
arrives when the service is back (A3; tried again for 3 days). Nobody is notified about their own
action, deactivated accounts are skipped, and so are users who switched that type off (see preferences).

| Type | When | Who is told |
|---|---|---|
| `TASK_ASSIGNED` | A task is created with, or reassigned to, an assignee | The new assignee |
| `TASK_UNASSIGNED` | A task is reassigned or unassigned | The previous assignee |
| `TASK_STATUS_CHANGED` | The status changes (status endpoint or edit) | Assignee and reporter |
| `TASK_PRIORITY_CHANGED` (A2) | The priority changes (without reassignment) | The assignee |
| `TASK_UPDATED` | Title/description or due date changes (without reassignment) | The assignee |
| `TASK_COMMENTED` | A comment is added | Assignee and reporter, unless they are mentioned in it |
| `TASK_MENTIONED` (A2) | A comment mentions somebody, or is changed so that it does | The people mentioned |
| `TASK_DUE_SOON` | An unfinished, assigned task in a live project is due within 24 hours (checked every 15 min) | The assignee — once per task and due time |
| `TASK_OVERDUE` (A2) | Such a task has become overdue (same check; not if that was more than 3 days ago) | The assignee — once per task and due time |
| `PROJECT_MEMBER_ADDED`, `PROJECT_MEMBER_REMOVED`, `PROJECT_ROLE_CHANGED` (A2) | Somebody else changes a person's place in a project | That person |

Notification object:

```json
{
  "id": 501, "type": "TASK_ASSIGNED", "title": "Task assigned to you",
  "message": "Ravi Kumar assigned you “Build login page”.",
  "referenceType": "TASK", "referenceId": 41,
  "read": false, "createdAt": "2026-12-18T09:10:00Z"
}
```

`referenceType` is `TASK` or `PROJECT`; both reference fields are null when there is nothing to open (`PROJECT_MEMBER_REMOVED`).

### `GET /api/notifications?unread=false&page=0&size=20`
Newest first, paginated (`size` ≤ 100). `unread=true` lists only unread ones.

### `GET /api/notifications/unread-count`
`{ "count": 3 }`. While the page has a [live connection](#live-updates-implemented--a2) the number arrives by itself; without one the
web app asks every 60 s while the tab is visible.

### `PATCH /api/notifications/{id}/read`
Marks one notification read (idempotent) and returns it. Another user's notification → **404**.

### `PATCH /api/notifications/{id}/unread` (A2)
The opposite, with the same rules.

### `POST /api/notifications/read-all`
Marks all of the caller's notifications read: `{ "updated": 3 }`.

### `GET /api/notifications/preferences` (Phase 7)
All twelve types, in the order above, whether the caller receives each, and whether also by email (A3):

```json
[{ "type": "TASK_ASSIGNED", "enabled": true, "optional": false, "email": true },
 { "type": "TASK_COMMENTED", "enabled": false, "optional": true, "email": null }, …]
```

`TASK_ASSIGNED`, `TASK_UNASSIGNED` and the three `PROJECT_…` types are always on (`optional: false`). `email` is `null` for types that are never
sent by email, and for all types if this server sends none, see [Emails](#emails-implemented--a3).

### `PUT /api/notifications/preferences` (Phase 7)
```json
{ "preferences": [{ "type": "TASK_COMMENTED", "enabled": false }, { "type": "TASK_ASSIGNED", "enabled": true, "email": false }] }
```
Applies only the listed types (≤ 20 entries) and returns the full list as above. `email` may be left out; then it stays as it is.
Switching off a type that is not optional, or giving `email` for a type that is never sent by email → **400**. Stored as rows in
`notification_mutes` (V7, V18); no row means "on".

### Emails (implemented — A3)

These notifications are also sent by email, if a mail server is set up (`MAIL_HOST`, see [README](../README.md#emails)):
`TASK_ASSIGNED`, `TASK_DUE_SOON`, `TASK_OVERDUE`, `PROJECT_MEMBER_ADDED`.

- The email leaves within about a minute after the notification. What the person has read in the app by then is not sent any more, and
  everything still waiting for the same person goes into one email.
- No email without a notification: whoever switches the notification off gets no email about it either.
- An email is tried again for up to 24 hours when the mail server cannot be reached or asks to try later, but is **never sent twice**: if it is unknown whether an
  email got through, it counts as failed.
- It contains the text of the notification and a link into the web app, nothing that signs anyone in.

**Emails about the account (A4)** cannot be switched off, and are no notifications: codes for two-factor sign-in, the link for a new password, and a
warning when the password was changed or two-factor sign-in was turned off. They leave at once. Their text and address are never stored; if the mail
server does not take one, it is tried again after 5, 20 and 60 seconds, and a restart of the service loses it. The person then asks for another.

### Live updates (implemented — A2)

A WebSocket at `/api/notifications/live` tells an open page at once what is new. It carries JSON text messages.

**Signing in.** A browser cannot send an `Authorization` header with a WebSocket, and in the address the token would end up in log
files. So the first message, within 10 seconds, must be the access token, and again whenever the page has a new one:

```json
{ "type": "sign-in", "token": "<access token>" }
```

The connection ends when the token does, and within 5 seconds after its session has ended (A4). The page may send nothing else.

| Message from the server | When |
|---|---|
| `{ "type": "ready", "unreadCount": 3 }` | After every sign-in message. From the first one on nothing is missed |
| `{ "type": "notification", "unreadCount": 4, "notification": { … } }` | A new notification (the object above) |
| `{ "type": "unread-count", "unreadCount": 2 }` | Notifications were marked as read or unread, perhaps in another tab |
| `{ "type": "project-changed", "projectId": 7 }` | Something in a project the person can see has changed: the project, its members, tasks, comments or files. It does not say what; the page loads it again with its own rights |
| `{ "type": "ping" }` | Every 25 seconds, so that both sides notice a broken connection |

| Closed with | Meaning | The web app |
|---|---|---|
| `4401` | No, invalid or expired token | gets a new token and connects again |
| `4429` | More than 10 connections of this person | tries again later, and asks regularly until then |
| `1008`, `1009` | A message that is not allowed, or too long | – |
| `1001`, `1013`, anything else | Restart, too many connections, interruption | connects again, after 1 second first and up to a minute later |

- **Who gets what:** notifications go to their recipient only. For `project-changed` the members of the project are looked up at that
  moment; administrators get it for every project.
- **From other websites** the connection is refused with 403 (`CORS_ALLOWED_ORIGINS`, checked by the gateway).
- **After an interruption** the page loads its data again, so nothing has to be repeated. Notifications are always in MySQL first.

---

## Team members (implemented — Phase 7)

### `GET /api/team?q=&projectId=&page=0&size=20&sort=name,asc` · authenticated

Members of the projects the caller can see (ADMIN: every live project; others: live projects they belong to),
one row per person. `projectId` narrows to one of those projects (**404** if the caller cannot see it).
`q` matches name, email or job title (case-insensitive). `sort`: `name` (default), `openTasks`, `workload`,
`overdueTasks`, `completedTasks` or `estimatedMinutes` (A2), each `,asc|desc`; ties by name. `size` 1–100. Someone outside every visible project is never listed.

```json
{
  "content": [{
    "userId": 4, "fullName": "Asha Rao", "email": "asha@example.com", "jobTitle": "Developer",
    "role": "EMPLOYEE", "active": true,
    "projects": [{ "id": 1, "name": "Website relaunch", "projectRole": "MEMBER" }],
    "openTasks": 7, "overdueTasks": 2, "completedTasks": 5, "estimatedMinutes": 960, "tasksWithoutEstimate": 1,
    "workload": "HIGH"
  }],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`projects` lists only visible projects. `openTasks` / `overdueTasks` count unfinished / overdue tasks assigned
to the person in those projects (or the chosen one); `workload` uses the dashboard rule. `completedTasks` were finished in the last 30
days. `estimatedMinutes` adds up the estimates of the open tasks, of which `tasksWithoutEstimate` have none. Moving tasks to somebody
else: [`POST /api/tasks/reassign`](#post-apitasksreassign--manage-a2). Adding someone to another project uses `POST /api/projects/{projectId}/members` (manage permission checked there).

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
  "workload": [ /* as dashboard teamWorkload: the 10 busiest people */ ],
  "performance": {
    "createdBefore": 38, "completedBefore": 30, "averageCompletionDays": 3.2, "onTime": 24, "late": 6, "onTimeRate": 0.8,
    "effort": { "tasks": 20, "estimatedMinutes": 3000, "trackedSeconds": 198000, "tasksLeftOut": 15 }
  }
}
```

| Field | Definition |
|---|---|
| `granularity` | `DAY` for periods up to 92 days, otherwise `WEEK` (7-day buckets starting at `from`; the last may be shorter) |
| `trend` | Every bucket of the period, empty ones included. `created`: tasks created in it; `completed`: tasks whose current `completedAt` falls in it |
| `totals.created` / `completed` | Same counts over the whole period |
| `totals.open` / `overdue`, `statusDistribution`, `priorityDistribution` | Right now, as on the dashboard (priority counts unfinished tasks) |
| `projects` | Every project in scope, by name. `total`/`done`/`open`/`overdue` right now; `progress` = done ÷ total rounded to 3 decimals, **null** without tasks; `createdInPeriod`/`completedInPeriod` for the period |
| `performance` (A5) | About the tasks completed in the period. `createdBefore`/`completedBefore`: in the period of the same length just before. `averageCompletionDays`: from creation to completion, **null** without completed tasks |
| `performance.onTime` / `late` | Completed by the due date or after it. A task without a due date is neither. `onTimeRate` = onTime ÷ (onTime + late), **null** if both are 0 |
| `performance.effort` | As on the dashboard, for the period |

---

## Reports (implemented — Phase 7, extended in A5) · ADMIN, PROJECT_MANAGER

**403** for `EMPLOYEE` (URL rule, `@PreAuthorize` and a service check). Parameters as Analytics, and the same projects, except for
productivity and time: these are about people, so they only cover the projects the caller **manages** (all for ADMIN). For a project the caller can
see but not manage they are empty.

### `GET /api/reports/projects`
`{ generatedAt, timeZone, from, to, totals, projects }` — the Analytics fields of the same names.

### `GET /api/reports/time` (A1)
Time recorded in the projects the caller **manages** (all for ADMIN): finished entries that start in the period.

```json
{ "generatedAt": "…", "timeZone": "Asia/Kolkata", "from": "2026-12-01", "to": "2026-12-30", "trackedSeconds": 12600,
  "projects": [{ "id": 7, "name": "Website relaunch", "trackedSeconds": 12600, "people": 2 }],
  "people": [{ "userId": 12, "fullName": "Nila Shah", "trackedSeconds": 9000, "tasks": 2 }],
  "tasks": [{ "id": 41, "title": "Build login page", "projectId": 7, "projectName": "Website relaunch",
              "trackedSeconds": 7200, "estimatedMinutes": 120, "totalSeconds": 9000 }] }
```

Most time first; `tasks` has at most 50 rows. `totalSeconds` is all time ever recorded on the task, which is what the estimate is
compared with.

### `GET /api/reports/productivity` (A5)
What people completed in the projects the caller manages. A task counts for the person it is assigned to.

```json
{ "generatedAt": "…", "timeZone": "Asia/Kolkata", "from": "2026-12-01", "to": "2026-12-30",
  "totals": { "completed": 12, "completedUnassigned": 1, "onTime": 8, "late": 2, "onTimeRate": 0.8, "averageCompletionDays": 2.5,
              "trackedSeconds": 90000 },
  "people": [{ "userId": 12, "fullName": "Nila Shah", "jobTitle": "Designer", "active": true, "completed": 7, "onTime": 5, "late": 1,
               "onTimeRate": 0.833, "averageCompletionDays": 2.1, "openTasks": 4, "overdueTasks": 1, "trackedSeconds": 54000 }] }
```

Everybody who is a member, holds a task or recorded time is listed, most completed tasks first; a deactivated account only if it has any of
these figures. `openTasks` and `overdueTasks` are right now,
everything else is for the period. The definitions are those of `performance` in Analytics.

### `GET /api/reports/{report}.xlsx` · `GET /api/reports/{report}.pdf` (A5)

The same figures as files. They are calculated by the same code as the screens, not a second time.

| `{report}` | Content |
|---|---|
| `projects` | One row per project, with progress and whether it is at risk |
| `tasks` | Tasks per status and project, and every task open at some point in the period |
| `productivity` | As above |
| `workload` | Per person, right now: open and overdue tasks, estimated hours, workload; also tasks due and completed in the period |
| `time` | Recorded time by project, person and task, against the estimates |
| `overdue` | Tasks that are overdue now **and were due in the period**; the heading also says how many were due before it |

`Content-Disposition: attachment; filename="taskflow-{report}_{from}_{to}.xlsx"`, `Cache-Control: no-store`. The first sheet, or the top of the
first page, says what the file is about: period, projects, totals, and when and in which time zone it was made.

- At most **50,000** rows as Excel and **5,000** as PDF. More → **400** asking for a shorter period or a single project.
- Text is always stored as text in Excel, so nothing in it can run as a formula, and hours, percentages and dates are real numbers and dates.
- The font in the PDF knows Latin, Greek, Cyrillic and Hebrew letters. Others appear as `?`, and a note in the PDF says so; Excel shows them all.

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

## Audit log (implemented — A3) · ADMIN only

Who did what, and when, in all of TaskFlow. Entries are only ever added; there is no endpoint to change or delete one, for nobody.

### `GET /api/audit?from=&to=&projectId=&userId=&action=&subjectType=&subjectId=&page=0&size=50`

Newest first, `size` ≤ 100. All filters are optional. `from` is included, `to` is not (ISO-8601 instants). `projectId` (A5) finds
everything about a project, its members, tasks and files. `userId` is who did it. `action`
can be given several times or as a list with commas. `subjectType`: `USER`, `PROJECT` or `TASK`.

```json
{
  "id": 812, "occurredAt": "2026-12-31T09:10:00Z", "action": "TASK_STATUS_CHANGED",
  "actor": { "id": 4, "name": "Emma Employee" },
  "subjectType": "TASK", "subjectId": 41, "subjectName": "Build login page", "projectId": 7,
  "affectedUser": null, "oldValue": "TODO", "newValue": "IN_PROGRESS",
  "requestId": "3f2c9a1e-…"
}
```

| About | Actions |
|---|---|
| Sign-in | `SIGNED_IN`, `SIGN_IN_FAILED`, `SIGNED_OUT`, `SESSION_REUSED` (an old session key was used again; the session was ended), `SESSION_ENDED` (from another device, A4) |
| Accounts | `USER_CREATED`, `USER_UPDATED`, `USER_ROLE_CHANGED`, `USER_ACTIVATED`, `USER_DEACTIVATED`, `PASSWORD_CHANGED`, `USER_PASSWORD_RESET`; since A4 `PASSWORD_RESET_REQUESTED`, `PASSWORD_RESET_BY_EMAIL`, `TWO_FACTOR_ENABLED`, `TWO_FACTOR_DISABLED` |
| Projects | `PROJECT_CREATED`, `PROJECT_UPDATED`, `PROJECT_ARCHIVED`, `PROJECT_RESTORED`, `MEMBER_ADDED`, `MEMBER_ROLE_CHANGED`, `MEMBER_REMOVED` |
| Tasks | `TASK_CREATED`, `TASK_UPDATED`, `TASK_STATUS_CHANGED`, `TASK_PRIORITY_CHANGED`, `TASK_ASSIGNEE_CHANGED`, `TASK_DUE_DATE_CHANGED`, `TASK_ESTIMATE_CHANGED`, `TASK_DEPENDENCY_ADDED`, `…_REMOVED`, `…_OVERRIDDEN`, `TASK_COMMENT_DELETED`, `TASK_DELETED` |
| Files | `FILE_ADDED`, `FILE_REPLACED`, `FILE_DELETED` |

- `SIGN_IN_FAILED` with `newValue` `WRONG_CODE` means: the password was right (A4). Network addresses are not in the audit log but in the
  sign-in history of the account.
- `actor` is `null` for a failed sign-in and for what the system does by itself, such as a recurring task.
- `subjectName` is the name at that time. For a member, `affectedUser` says whose membership it was.
- **Never recorded:** passwords, tokens, the text of comments and descriptions, and the address typed at a failed sign-in, because people
  type passwords there by mistake. If the address belongs to an account, the account is recorded.
- An entry appears a moment after the change. It is saved together with the change, so it cannot be lost if a service stops in between.

### `GET /api/audit/export.xlsx` · `GET /api/audit/export.pdf` (A5)

Everything the same filters find, as a file, with times in `tz` (default `UTC`). The rules for files are those of the
[reports](#reports-implemented--phase-7-extended-in-a5--admin-project_manager), limits included. If the names of people cannot be looked up
at the moment, the file says `User 12` instead.

---

## System status (implemented — A3) · ADMIN only

### `GET /api/system/status`

Asks all four services at that moment. A service that does not answer has `"available": false` and nothing else.

```json
{
  "checkedAt": "2026-12-31T09:10:00Z",
  "services": [{
    "service": "task-service", "available": true, "startedAt": "2026-12-31T06:00:00Z",
    "database": { "up": true, "millis": 2 }, "redis": { "up": true, "millis": 1 },
    "memory": { "usedMb": 143, "maxMb": 256 },
    "outgoingEvents": { "waiting": 0, "oldestSince": null, "failed": 0 },
    "jobs": [{ "name": "recurring-tasks", "lastRunAt": "2026-12-31T09:09:30Z", "lastMillis": 12, "lastHandled": 0, "failingSince": null }]
  }],
  "email": { "configured": true, "waiting": 0, "sentToday": 12, "failedToday": 0, "accountSentToday": 3, "accountFailedToday": 0 },
  "liveConnections": 5
}
```

`outgoingEvents` is what still has to reach notification-service, `null` for that service itself. `email` counts notifications, of which
several can share one email; `accountSentToday` and `accountFailedToday` count the emails about accounts (A4). All four cover the last 24 hours. With several instances of a service, one of them
answers for itself.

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

**Events (A3).** The three endpoints with events need the header `X-Event-Id` (a UUID chosen by the sender). The sender stores an event
together with the change it is about (`outgoing_events`), repeats it until it gets `204`, and gives up after 3 days. An event with
an ID that has arrived before has no effect. Contract and client: `common.events.EventKind` / `HttpEventDelivery`.

### `POST /internal/audit/events` · notification-service (A3)
One entry for the [audit log](#audit-log-implemented--a3--admin-only), with IDs instead of names: `action`, `occurredAt` and `subjectType` are required.
```json
{
  "action": "TASK_STATUS_CHANGED", "occurredAt": "2026-12-31T09:10:00Z", "actorUserId": 4, "subjectType": "TASK", "subjectId": 41,
  "subjectName": "Build login page", "projectId": 7, "affectedUserId": null, "oldValue": "TODO", "newValue": "IN_PROGRESS"
}
```
`204`.

### `GET /internal/status` · auth-, project- and task-service (A3)
One entry of `services` in the [system status](#system-status-implemented--a3--admin-only).

### `GET /internal/emails/account` · `POST /internal/emails/account` · notification-service (A4)
Emails about an account. `GET` says whether emails can be sent: `204`, or `409 EMAIL_NOT_SET_UP`. `POST` takes one, `202`:
```json
{ "kind": "SIGN_IN_CODE", "userId": 4, "address": "emma@example.com", "fullName": "Emma Employee", "secret": "123456", "validUntil": "2026-12-31T09:20:00Z" }
```
`kind`: `SIGN_IN_CODE`, `TWO_FACTOR_CODE`, `PASSWORD_RESET` (with `secret`), `PASSWORD_CHANGED`, `TWO_FACTOR_OFF` (without). It is not an event
and not saved anywhere, because of the secret. Contract and client: `notification.api.AccountEmails` / `HttpAccountEmails`.

### `POST /internal/notifications/task-events` · notification-service
One task event; creates the notifications listed under [Notifications](#notifications-implemented--phase-6-extended-in-a2--authenticated-always-the-callers-own).

Request — `kind` (`ASSIGNED`, `UNASSIGNED`, `STATUS_CHANGED`, `PRIORITY_CHANGED`, `UPDATED`, `COMMENTED`, `MENTIONED`), `taskId`, `taskTitle`, `actorUserId` and
`reporterUserId` are required (`400` otherwise); the others depend on the kind and may be null:
```json
{
  "kind": "STATUS_CHANGED", "taskId": 12, "taskTitle": "Fix login", "actorUserId": 4,
  "assigneeUserId": 4, "previousAssigneeUserId": null, "reporterUserId": 2,
  "oldValue": "TODO", "newValue": "IN_PROGRESS", "changes": [], "mentionedUserIds": []
}
```
`204`. `503` when auth-service cannot be asked who to notify; then nothing is created.

### `POST /internal/notifications/membership-events` · notification-service (A2)
Somebody was added to or removed from a project, or got another project role.
```json
{ "kind": "ADDED", "projectId": 7, "projectName": "Website", "userId": 4, "actorUserId": 2, "projectRole": "MEMBER" }
```
`kind`: `ADDED`, `REMOVED`, `ROLE_CHANGED`. `204`.

### `POST /internal/notifications/project-changes/{projectId}` · notification-service (A2)
No body. Sends the `project-changed` signal to everybody who can see the project and has the web app open. Sent by project-service and
task-service after a change is saved, in the background. Not repeated if it is lost: pages also load their data again by themselves. Contract
and client: `notification.api.ProjectEventReceiver` / `HttpProjectEventReceiver`. `204`.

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
