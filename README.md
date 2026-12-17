# TaskFlow — Smart Task Management System

A web application for teams to create projects, assign and track tasks, monitor deadlines and workload,
and receive in-app notifications.

- **Frontend:** React + Vite + TypeScript, React Router, TanStack Query, Tailwind CSS, Recharts
- **Backend:** Java 17, Spring Boot 3.x, Spring Security + JWT, Spring Data JPA, Flyway
- **Data:** MySQL 8, Redis
- **Delivery:** Docker Compose, GitHub Actions, Nginx

Requirements: [docs/SRS_v1.0.pdf](docs/SRS_v1.0.pdf) · Plan and phase status: [docs/DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md) ·
Agent rules: [CLAUDE.md](CLAUDE.md)

## Status

| Phase | State |
|---|---|
| 0 — Discovery & plan | Done |
| 1 — Frontend foundation | Done — shell, routes, UI kit, login UI, dashboard widgets (demo data only) |
| 2 — Backend foundation | Next |
| 3–12 | Not started |

API contracts: [docs/API_CONTRACTS.md](docs/API_CONTRACTS.md)

## Prerequisites

| Tool | Version |
|---|---|
| Node.js | 20+ (tested with 22) |
| Java | 17+ |
| Docker Desktop | Running, for MySQL / Redis |

Maven is **not** required globally — the backend will ship a Maven Wrapper (`mvnw`).

## Local setup

```bash
# 1. Environment
cp .env.example .env        # then edit the placeholders

# 2. Frontend
cd frontend
npm install
npm run dev                 # http://localhost:5173
```

Backend and infrastructure instructions will be added in Phase 2.

### Demo mode (until the backend exists)

```bash
cd frontend
npm run dev:demo            # http://localhost:5173
```

Sign in with `admin@demo.local`, `pm@demo.local` or `employee@demo.local` and password `Demo@12345`.
API calls are answered in the browser by [frontend/src/dev/demoAdapter.ts](frontend/src/dev/demoAdapter.ts) with
fictional sample data; a banner marks every page. Demo code is compiled out of production builds and will be
deleted once the real APIs exist (Phase 6).

Note: the access token is held in memory only, so a full page reload signs you out. Phase 3 adds an
HttpOnly refresh-token cookie to keep sessions across reloads.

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
├── dev/          demo-mode adapter + fixtures (dev only, removed in Phase 6)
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
