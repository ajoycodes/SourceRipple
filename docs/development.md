# Development

How to run SourceRipple from source, find your way around and test a change. The rules for branches,
commits and reviews are in [CONTRIBUTING.md](../CONTRIBUTING.md).

## Run from source

You need Java 21, Node.js 22, pnpm (through `corepack enable`) and Docker.

```sh
cp .env.example .env                                                    # once
docker compose up -d db                                                 # starts PostgreSQL on localhost:5432
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local   # uses dev defaults from application-local.yml
cd frontend && pnpm install && pnpm dev                                 # http://localhost:5173, proxies /api to :8080
```

Demo accounts: the seeder creates `maintainer@demo.local` and `reviewer@demo.local` (password from `SOURCERIPPLE_DEMO_USER_PASSWORD`, default `dev-demo-user-password`) in Demo Org. Sign in with them on the normal login page.

### IntelliJ IDEA

1. Open the repository folder in IntelliJ IDEA and import `backend/pom.xml` as a Maven project (right-click `backend/pom.xml` -> **Add as Maven Project** if not detected automatically).
2. Set the project SDK to Java 21 in **Project Structure**.
3. Copy `.env.example` to `.env` (once; the `local` profile reads it) and start PostgreSQL with `docker compose up -d db`.
4. Run the shared **SourceRippleApplication** configuration (`.run/SourceRippleApplication.run.xml`, active profile `local`).
5. Sign in with `admin@example.com` / `dev-admin-password` or one of the demo accounts from `.env.example`.

## Repository layout

| Path | Contents |
|---|---|
| `backend/` | Spring Boot (Java 21, Maven), layered packages under `io.sourceripple` (see below) |
| `frontend/` | React 19 + TypeScript + Vite SPA (pnpm) |
| `infra/` | Prometheus, Grafana provisioning, Cloud Run notes |
| `docs/` | Architecture, API reference, deployment and these pages |
| `loadtest/` | k6 load test and its results |
| `scripts/` | Git hooks |

### Backend packages

```
backend/src/main/java/io/sourceripple/
├─ config/              Spring configuration, security chains, properties
├─ controller/          REST controllers
├─ dto/<feature>/       request and response records
├─ entity/              JPA entities and their enums
├─ exception/           error codes, exceptions and the global handler
├─ repository/          Spring Data repositories
├─ security/            access checks, login and session helpers
└─ service/<feature>/   business logic, one folder per feature
```

Tests follow the same features and are grouped by type first, in `unit/`, `integration/` and `repository/`.

## Tests

| Suite | Command | Notes |
|---|---|---|
| Unit tests (`*Test`, JUnit and Mockito) | `cd backend && ./mvnw test` | 50 tests, no Docker needed |
| Unit and integration tests (`*IT`, MockMvc and Testcontainers) | `cd backend && ./mvnw verify` | 81 tests against a real PostgreSQL 17, needs Docker |
| Frontend checks | `cd frontend && pnpm lint && pnpm typecheck && pnpm build` | Format with `pnpm format` |
| Load test (k6) | `./loadtest/run.sh` | See [loadtest/README.md](../loadtest/README.md) |

Test reports land in `backend/target/surefire-reports` and `backend/target/failsafe-reports`, and
coverage in `backend/target/site/jacoco` and `jacoco-it`. CI uploads them as the `backend-reports`
artifact.

Good tests to read first: `GoldenFlowIT` runs the whole product once, `TenantIsolationIT` proves that
other organizations see nothing, and `SsrfBlockIT` proves that local addresses are refused.

## Features hidden in the web app

Some built features are hidden from the interface by the flags in `frontend/src/app/features.ts`. Their code and endpoints stay in place, and setting a flag to `true` shows the feature again:

- the notifications page, the sidebar bell and the **Notify on change** option on a new watch. In-app notifications are still recorded;
- creating and switching organizations. A new maintainer gets one workspace automatically, and members are still added in Settings;
- the ⌘K command palette and every keyboard shortcut;
- the Graph view of the dependency map. The table stays.

The webhook test ping and the admin monitoring endpoints were removed from the backend. Project API keys and the MCP server were removed in `V9` and brought back in `V10`.

## Security headers

Every page and API response carries:
- a Content-Security-Policy that allows only this origin and `https://api.github.com` (for the star count);
- `Referrer-Policy: strict-origin-when-cross-origin`;
- `X-Content-Type-Options: nosniff`;
- `X-Frame-Options: DENY`.

`SecurityConfig` sets them.
