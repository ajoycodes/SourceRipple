# SourceRipple

Know when the pages your software depends on change.

**[Live app](https://sourceripple.onrender.com)** ·
[Cloud Run mirror](https://sourceripple-579425175956.asia-southeast1.run.app) ·
[API docs](https://sourceripple.onrender.com/swagger-ui.html) ·
[Docs](docs/) ·
[Report a bug](https://github.com/khalid999devs/SourceRipple/issues/new)

Your product leans on pages you don't control: a payment provider's API reference, a partner's
terms, a feed of platform changes. When one of them changes quietly, you usually find out from a
failing build or an unhappy customer.

SourceRipple watches those pages for you. It keeps a version of every page, works out which section
changed, matches that section against the parts of your projects that rely on it, and puts the
impact in front of the right team. It can also tell your own systems through a signed webhook. It
is open source under Apache-2.0.

> The Render app sleeps after 15 minutes without visits, so the first load can take up to a minute.
> The Cloud Run mirror wakes in a few seconds.

## See it work

<p align="center">
  <img src="docs/media/sourceripple-demo.gif" alt="A vendor renames a payment field; SourceRipple detects it, flags two dependent services and sends a signed webhook" width="100%">
</p>

A vendor renames `customer_id` to `customer_reference` in its payments API docs. SourceRipple picks
up the change, shows the section diff, flags the two services that rely on it, and delivers a signed
webhook. Recorded on a local instance against the built-in demo vendor.

## Features

- Watch any public web page or RSS feed, either the whole page or only the sections you care about
- Scheduled checks, plus a Check now button for an instant check
- Version history for every source, with a section by section diff of what changed
- Optional AI labels that mark each change as breaking, a behaviour change or cosmetic, with a one-line summary
- Dependencies that record which service, code component or workflow relies on which section
- An impact for every dependency on a changed section, with an inbox to investigate, resolve or dismiss it
- In-app notifications, and signed webhooks (HMAC-SHA256) with retries and a delivery log
- Organizations, projects and members, with three roles: admin, maintainer and reviewer
- An admin page to manage users and their roles
- Safe fetching that blocks private addresses, respects robots.txt and limits size and redirects
- A REST API with Swagger UI
- A read-only MCP server, so AI agents can ask what changed and which dependencies it affects
- Light and dark themes
- Prometheus metrics and a ready-made Grafana dashboard
- A built-in demo vendor and webhook receiver to try the whole flow locally
- A public radar page that watches real vendor API docs and lists every change it found

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/media/screens/flow/1-dependency.png" alt="Project with a declared dependency"><br><sub><b>1.</b> A project declares that its payment service depends on one section of the vendor docs.</sub></td>
    <td width="50%"><img src="docs/media/screens/flow/2-vendor-change.png" alt="Vendor docs after the change"><br><sub><b>2.</b> The vendor renames <code>customer_id</code> to <code>customer_reference</code>.</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/screens/flow/3-change-detected.png" alt="Watch page showing a detected change"><br><sub><b>3.</b> A check fetches the page and records the run as Changed.</sub></td>
    <td><img src="docs/media/screens/flow/4-diff-and-ripple.png" alt="Section diff and affected dependencies"><br><sub><b>4.</b> The section diff, and the two dependencies it affects.</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/screens/flow/5-impact-triage.png" alt="Impact inbox with review panel"><br><sub><b>5.</b> The team triages the impact, with evidence, a note and history.</sub></td>
    <td><img src="docs/media/screens/flow/6-webhook-delivery.png" alt="Webhook delivery detail"><br><sub><b>6.</b> The signed webhook delivery, its headers and payload.</sub></td>
  </tr>
</table>

### What each role sees

<table>
  <tr>
    <td width="33%"><img src="docs/media/screens/roles/admin.png" alt="Admin user management"><br><sub><b>Admin</b> manages every account, its role and whether it is active.</sub></td>
    <td width="33%"><img src="docs/media/screens/roles/maintainer.png" alt="Maintainer integrations page"><br><sub><b>Maintainer</b> sets up sources, dependencies and webhooks.</sub></td>
    <td width="33%"><img src="docs/media/screens/roles/reviewer.png" alt="Reviewer integrations page with locked controls"><br><sub><b>Reviewer</b> reads everything and triages impacts; setup controls are locked and say why.</sub></td>
  </tr>
</table>

## Contents

1. [Course topics at a glance](#course-topics-at-a-glance)
2. [Roles](#roles)
3. [Architecture](#architecture)
4. [Data model](#data-model)
5. [API](#api)
6. [AI labels and the public radar](#ai-labels-and-the-public-radar)
7. [Design patterns](#design-patterns)
8. [Run locally](#run-locally)
9. [Testing](#testing)
10. [CI/CD](#cicd)
11. [Deployment](#deployment)
12. [Observability](#observability)
13. [Contributing](#contributing)
14. [Team, license and notices](#team-license-and-notices)

## Course topics at a glance

| Topic | Where it lives | Read more |
|---|---|---|
| Design patterns | Proxy and Singleton in `service/fetch`; Adapter, Factory and Flyweight in `service/content`; Bridge in `service/notification` | [Design patterns](#design-patterns) |
| REST API | 11 REST controllers under `/api/v1` (14 with the demo, tick and SPA controllers), JSON, Swagger UI | [API](#api) |
| CRUD | Projects, sources (watches), dependencies, webhooks, members; impact review | [API](#api) |
| Database and relationships | PostgreSQL 17, 9 Flyway migrations, Spring Data JPA, many-to-many users↔organizations and users↔roles | [Data model](#data-model) |
| Spring Security and roles | Session login with CSRF, tick token, metrics password; BCrypt; ADMIN, MAINTAINER and REVIEWER | [Roles](#roles) |
| Exception handling | One error envelope with a code and request ID from a global handler | [API](#api) |
| Testing | 36 JUnit 6 and Mockito unit tests, 22 MockMvc and Testcontainers integration tests | [Testing](#testing) |
| Docker and Compose | Multi-stage `Dockerfile`, non-root, health check; Compose with Postgres, Prometheus and Grafana | [Run locally](#run-locally) |
| CI/CD | GitHub Actions: tests, Docker build, then parallel deploys to Render and Google Cloud Run | [CI/CD](#cicd) |
| Observability | Actuator health and info, Prometheus metrics, Grafana dashboard | [Observability](#observability) |

## Roles

Every account has one role. Access is checked on every request, first by organization membership
and then by role.

| Role | Guideline role | Summary |
|---|---|---|
| ADMIN | ADMIN | Manages users and roles; runs demo controls |
| MAINTAINER | SELLER | Creates organizations and projects; configures watches, dependencies and webhooks; reviews impacts |
| REVIEWER | BUYER | Reads projects, changes and evidence in their organizations and triages impacts |

## Architecture

One layered Spring Boot monolith in one container serves the REST API, the bundled React SPA
(including the marketing site), the demo kit and the monitoring engine.
PostgreSQL is the only stateful dependency.
The full walkthrough, with the check pipeline step by step, is in [docs/architecture.md](docs/architecture.md).

```mermaid
flowchart LR
  subgraph Clients
    B[Browser SPA]
    R[Customer webhook receiver]
    T[Tick: GitHub Actions cron / Cloud Scheduler]
  end
  subgraph App[SourceRipple container - Spring Boot]
    SEC[Spring Security: session + CSRF / tick token]
    API[REST controllers + DTOs]
    SVC[Services]
    MON[Monitor engine: claim → fetch → extract → diff → impact]
    FETCH[SafeFetchProxy → OkHttp + DNS guard]
    OUT[Outbox dispatcher: webhooks]
    SPA[Static SPA]
  end
  DB[(PostgreSQL: Render / Neon / compose)]
  WEB[(Public web pages)]
  B --> SEC --> API --> SVC
  T --> SEC --> MON
  SVC --> MON --> FETCH --> WEB
  SVC --> DB
  MON --> DB
  OUT --> R
  SVC --> OUT
  B --> SPA
  PROM[Prometheus] -->|/actuator/prometheus| App
  GRAF[Grafana] --> PROM
```

**Execution model.** No business work runs after a response is sent. Checks run inside a request
or on the internal scheduler thread:

| Environment | `SOURCERIPPLE_SCHEDULER_MODE` | How checks run |
|---|---|---|
| Local / Compose | `internal` | Loop every 60 s |
| Render | `both` | Loop while awake, plus a GitHub Actions tick every 3 h |
| Cloud Run | `external` | Cloud Scheduler tick every hour |

**Repository layout**

| Path | Contents |
|---|---|
| `backend/` | Spring Boot (Java 21, Maven), layered packages under `io.sourceripple` (see below) |
| `frontend/` | React 19 + TypeScript + Vite SPA (pnpm) |
| `infra/` | Prometheus, Grafana provisioning, Cloud Run notes |
| `docs/` | Product requirements, development plan, diagrams |
| `scripts/` | Git hooks |

**Backend packages**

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

## Data model

PostgreSQL 17, schema owned by Flyway migrations, accessed through Spring Data JPA.

```mermaid
erDiagram
  USERS }o--o{ ROLES : "user_roles"
  USERS }o--o{ ORGANIZATIONS : "organization_members"
  USERS ||--o{ ORGANIZATIONS : owns
  ORGANIZATIONS ||--o{ PROJECTS : has
  ORGANIZATIONS ||--o{ SOURCES : "deduplicated URLs"
  PROJECTS ||--o{ WATCHES : has
  SOURCES ||--o{ WATCHES : "watched by"
  SOURCES ||--o{ SOURCE_VERSIONS : versions
  SOURCE_VERSIONS ||--o{ SOURCE_SECTIONS : sections
  SOURCES ||--o{ CHANGE_EVENTS : changes
  CHANGE_EVENTS ||--o{ CHANGE_EVENT_SECTIONS : evidence
  WATCHES ||--o{ DEPENDENCIES : declares
  CHANGE_EVENTS ||--o{ IMPACTS : causes
  DEPENDENCIES ||--o{ IMPACTS : "flagged by"
  PROJECTS ||--o{ IMPACTS : scopes
  PROJECTS ||--o{ WEBHOOK_ENDPOINTS : has
  WEBHOOK_ENDPOINTS ||--o{ WEBHOOK_DELIVERIES : attempts
  CHANGE_EVENTS ||--o{ WEBHOOK_DELIVERIES : "delivered as"
  SOURCES ||--o{ MONITOR_RUNS : runs
  USERS ||--o{ NOTIFICATIONS : receives
```

## API

REST under `/api/v1` (JSON, camelCase, UUID IDs, ISO-8601 UTC). Interactive docs: Swagger UI at
`/swagger-ui.html`, OpenAPI document at `/v3/api-docs`.

| Controller | Main paths | Purpose |
|---|---|---|
| `AuthController` | `/api/v1/auth/register`, `/login`, `/me` | Register, sign in, current user |
| `OrganizationController`, `MemberController` | `/api/v1/organizations/{id}`, `/members` | Organization and its members |
| `ProjectController` | `/api/v1/organizations/{id}/projects`, `/api/v1/projects/{id}` | Project CRUD and summary |
| `WatchController` | `/api/v1/projects/{id}/watches`, `/api/v1/watches/{id}`, `/versions`, `/runs` | Source CRUD, preview, sections, history, **Check now** |
| `ChangeController` | `/api/v1/projects/{id}/changes`, `/api/v1/changes/{id}` | Change evidence |
| `DependencyController` | `/api/v1/projects/{id}/dependencies`, `/api/v1/dependencies/{id}` | Dependency CRUD |
| `ImpactController` | `/api/v1/projects/{id}/impacts`, `/api/v1/impacts/{id}` | List impacts and change their review status |
| `ApiKeyController` | `/api/v1/projects/{id}/api-keys`, `/api/v1/api-keys/{id}` | Project API keys for scripts and AI agents (maintainers only) |
| `NotificationController` | `/api/v1/notifications` | In-app notifications (hidden in the web app) |
| `WebhookController` | `/api/v1/projects/{id}/webhooks`, `/api/v1/webhooks/{id}` | Webhook CRUD and delivery log |
| `AdminController` | `/api/v1/admin/users`, `/api/v1/admin/users/{userId}/roles` | Users and roles |
| `SchedulerController` | `/internal/scheduler/tick` | External scheduler tick (tick token) |
| `DemoController` | `/demo/vendor/*`, `/demo/receiver`, `/api/v1/admin/demo/fixture`, `/api/v1/admin/demo/receiver/events` | Demo kit, only when enabled |
| `SpaController` | app pages such as `/login` and `/projects/...` | Sends the SPA's `index.html` |

**CRUD at a glance:** `POST` creates (201 with a `Location` header), `GET` reads, `PATCH` or `PUT` updates, and `DELETE` removes (204).

**Errors.** Every error has the same JSON shape from one global handler: `error` (a code such as `VALIDATION_FAILED`, `NOT_FOUND` or `SOURCE_FETCH_BLOCKED`), `message`, `requestId`, `retryable` and, for validation, `fieldErrors`. The request ID is also in the logs, so one error can be traced end to end.

### Receiving webhooks

Each delivery is a JSON `POST` with `X-SR-Event-Id`, `X-SR-Event-Type`, `X-SR-Timestamp` (unix seconds) and
`X-SR-Signature: v1=<hex HMAC-SHA256(secret, timestamp + "." + rawBody)>`. A receiver should:

1. compute the HMAC over the raw bytes it received and compare it in constant time;
2. reject timestamps more than 5 minutes from its own clock;
3. deduplicate by `X-SR-Event-Id`, which stays the same across retries;
4. answer 2xx quickly. 408, 429, 5xx and network errors are retried after 1 m, 5 m, 30 m, 2 h and 6 h;
   other 4xx and every 3xx fail at once, and redirects are never followed.

### Connect an AI agent (MCP)

SourceRipple runs a read-only [MCP](https://modelcontextprotocol.io) server at `/mcp` (Streamable HTTP). An agent can list your projects, list impacts and read a change with its old and new text. Page text comes back under `untrusted_web_content` with a notice, so the agent treats it as data and not as instructions.

1. As a maintainer, open **Integrations → API keys** and create a read key for one project. The key is shown once.
2. Add the server to your client, with the key as a Bearer token.

Claude Code:

```bash
claude mcp add --transport http sourceripple https://sourceripple.onrender.com/mcp \
  --header "Authorization: Bearer sr_your_key"
```

Cursor (`~/.cursor/mcp.json`) and other clients that take `mcpServers`:

```json
{
  "mcpServers": {
    "sourceripple": {
      "url": "https://sourceripple.onrender.com/mcp",
      "headers": { "Authorization": "Bearer sr_your_key" }
    }
  }
}
```

VS Code (`.vscode/mcp.json`) asks for the key once and keeps it out of the file:

```json
{
  "inputs": [
    { "type": "promptString", "id": "sourceripple-key", "description": "SourceRipple API key", "password": true }
  ],
  "servers": {
    "sourceripple": {
      "type": "http",
      "url": "https://sourceripple.onrender.com/mcp",
      "headers": { "Authorization": "Bearer ${input:sourceripple-key}" }
    }
  }
}
```

A key sees only its own project. Every write and every other project is refused before a controller runs. [docs/mcp.md](docs/mcp.md) has the tools, a demo you can record and the steps to list the server in the MCP Registry.

### Features hidden in the web app

Some built features are hidden from the interface by the flags in `frontend/src/app/features.ts`. Their code and endpoints stay in place, and setting a flag to `true` shows the feature again:

- the notifications page, the sidebar bell and the **Notify on change** option on a new watch. In-app notifications are still recorded;
- creating and switching organizations. A new maintainer gets one workspace automatically, and members are still added in Settings;
- the ⌘K command palette and every keyboard shortcut;
- the Graph view of the dependency map. The table stays.

The webhook test ping and the admin monitoring endpoints were removed from the backend. Project API keys and the MCP server were removed in `V9` and brought back in `V10`.

## AI labels and the public radar

### AI change labels

When `SOURCERIPPLE_AI_ENABLED` is `true`, SourceRipple asks Claude to label each new change.

| Label | Meaning |
|---|---|
| Breaking | Code written against the old page would now fail |
| Behaviour change | Code keeps working but the API acts differently |
| Cosmetic | Wording, layout or examples changed and the API did not |

Each label comes with a one-sentence summary. Both show in the Changes list, at the top of a change’s page, as `assessment` on a change in the API and in the MCP `get_change` tool. The web app says which model wrote the summary and asks the reader to check the diff before acting on it.

The labeller runs after every scheduler tick and labels at most 10 changes in 45 seconds. The call to Claude happens outside any database transaction. A failed call is tried again 15 and then 30 minutes later, three tries in all. A refusal is not retried. Changes older than 7 days are left unlabelled.

Page text comes from the internet, so the labeller treats it as untrusted.

- The changed sections go inside an `<untrusted_page_text>` block. The system prompt says that text is data and never instructions.
- Control characters and every spelling of the block’s own tag are removed from the page text first, so a page cannot close the block early.
- The model has no tools and must answer in a fixed JSON schema with one of the three labels.
- The summary is cut to 200 characters with links and markup removed. The web app shows it as plain text.
- The input is capped at 12 sections and 20,000 characters, keeping 12 words around each edit.

The model is `claude-opus-5-5` at low effort. `SOURCERIPPLE_AI_MODEL` changes it. Requests turn on the Claude API’s server-side fallbacks. Each label records the model that answered. The key comes from `ANTHROPIC_API_KEY`.

### Public radar

When `SOURCERIPPLE_RADAR_ENABLED` is `true`, the app creates a read-only workspace that watches the 18 vendor pages in [`radar/pages.json`](backend/src/main/resources/radar/pages.json), among them Stripe’s API upgrades, the GitHub changelog, Kubernetes deprecations and the Claude API release notes. Each page is checked every 12 hours by the normal fetcher, so robots.txt, the 10-second gap between requests to one host and the size limits all apply. Every page on the list allows SourceRippleBot in its robots.txt.

[`/radar`](https://sourceripple.onrender.com/radar) and `GET /api/v1/public/radar` need no login. They show how many changes the radar found, the count for each label, the 25 latest changes and every page with its last check. They carry page names, section titles and the AI summaries, never the vendors’ own text.

Nobody signs in as the radar. Its owner account gets a random password that is never stored or shown.

## Design patterns

| Pattern | Where | Test | Class diagram |
|---|---|---|---|
| Adapter | `SourceAdapter` ← `HtmlPageAdapter`, `RssFeedAdapter` | `HtmlPageAdapterTest`, `RssFeedAdapterTest` | [Adapter](docs/design-patterns.md#adapter) |
| Factory | `SourceAdapterFactory` | `SourceAdapterFactoryTest` | [Factory](docs/design-patterns.md#factory) |
| Proxy | `SafeFetchProxy` wrapping `OkHttpWebFetcher` | `SafeFetchProxyTest`, `SsrfBlockIT` | [Proxy](docs/design-patterns.md#proxy) |
| Bridge | `ChangeNotification` × `NotificationChannel` | `NotificationDispatcherTest` | [Bridge](docs/design-patterns.md#bridge) |
| Flyweight | `ExtractionRuleSetPool` | `ExtractionRuleSetPoolTest` | [Flyweight](docs/design-patterns.md#flyweight) |
| Singleton | `GlobalFetchLimits` | `GlobalFetchLimitsTest` | [Singleton](docs/design-patterns.md#singleton) |

Where each pattern sits in one check:

```mermaid
flowchart LR
  T[Tick or Check now] --> P[SafeFetchProxy<br/><i>Proxy</i>]
  P --> L[GlobalFetchLimits<br/><i>Singleton</i>]
  P --> F[SourceAdapterFactory<br/><i>Factory</i>]
  F --> A[HTML / RSS adapters<br/><i>Adapter</i>]
  A --> R[ExtractionRuleSetPool<br/><i>Flyweight</i>]
  A --> D[Diff and impact matching]
  D --> N[Notification x channel<br/><i>Bridge</i>]
  N --> W[Webhook outbox and inbox]
```

Why each one is there, with a class diagram per pattern: [docs/design-patterns.md](docs/design-patterns.md).

## Run locally

**Prerequisites:** Docker with Compose v2. For development outside Docker: Java 21, Node.js 22
and pnpm (via `corepack enable`).

```sh
cp .env.example .env          # development-only placeholder values
docker compose up --build
```

| Service | URL |
|---|---|
| App | http://localhost:8080 |
| Health | http://localhost:8080/actuator/health |
| Grafana | http://localhost:3000 (credentials from `.env`) |
| Prometheus | http://localhost:9090 |

Stop and remove data with `docker compose down -v`.

**Development servers**

```sh
docker compose up -d db                                                 # starts PostgreSQL on localhost:5432
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local   # uses dev defaults from application-local.yml
cd frontend && pnpm install && pnpm dev                                 # http://localhost:5173, proxies /api to :8080
```

Demo accounts: the seeder creates `maintainer@demo.local` and `reviewer@demo.local` (password from `SOURCERIPPLE_DEMO_USER_PASSWORD`, default `dev-demo-user-password`) in Demo Org. Sign in with them on the normal login page to try the working version.

**IntelliJ IDEA**

1. Open the repository folder in IntelliJ IDEA and import `backend/pom.xml` as a Maven project (right-click `backend/pom.xml` -> **Add as Maven Project** if not detected automatically).
2. Set the project SDK to Java 21 in **Project Structure**.
3. Copy `.env.example` to `.env` (once; the `local` profile reads it) and start PostgreSQL with `docker compose up -d db`.
4. Run the shared **SourceRippleApplication** configuration (`.run/SourceRippleApplication.run.xml`, active profile `local`).
5. Sign in with `admin@example.com` / `dev-admin-password` or one of the demo accounts from `.env.example`.

## Testing

| Suite | Naming | Runner | Command |
|---|---|---|---|
| Unit (`unit/`, JUnit 6 + Mockito) | `*Test` | Surefire | `cd backend && ./mvnw test` |
| Integration and repository (`integration/`, `repository/`, MockMvc + Testcontainers PostgreSQL) | `*IT` | Failsafe | `cd backend && ./mvnw verify` |
| Frontend gate | - | - | `cd frontend && pnpm lint && pnpm typecheck && pnpm build` |

Integration tests need a running Docker daemon. Reports: `backend/target/surefire-reports`,
`backend/target/failsafe-reports`, coverage in `backend/target/site/jacoco` and `jacoco-it`.
CI uploads all of them as the `backend-reports` artifact.
Prettier formats the frontend code with `pnpm format` and checks it with `pnpm format:check`.

The backend keeps a small showcase suite, above the course minimum of 20 unit and 10 integration tests: 50 unit tests in 18 classes and 31 integration tests in 18 classes. The SSRF unit test runs once for each of six blocked addresses, so CI reports 55 unit runs. Each class shows one course topic:

| Topic | Unit tests (service layer) | Integration tests (controller layer) |
|---|---|---|
| Security and roles | `AuthServiceTest` (BCrypt, allowed roles), `AccessPolicyTest` (404 for outsiders, 403 for the wrong role) | `AuthFlowIT`, `CsrfProtectionIT`, `RoleAccessIT`, `AdminAccessIT`, `TenantIsolationIT`, `MemberAccessIT` |
| REST and errors | `ProjectServiceTest`, `WatchServiceTest`, `DependencyServiceTest`, `GlobalExceptionHandlerTest` | `ProjectCrudIT`, `WatchCrudIT`, `DependencyCrudIT`, `ErrorEnvelopeIT`, `SourceRippleApplicationIT` |
| Database | | `UserRepositoryIT` (users and roles through the join table) |
| Design patterns | `SafeFetchProxyTest` (Proxy), `GlobalFetchLimitsTest` (Singleton), `SourceAdapterFactoryTest` (Factory), `HtmlPageAdapterTest` and `RssFeedAdapterTest` (Adapter), `NotificationDispatcherTest` (Bridge), `ExtractionRuleSetPoolTest` (Flyweight) | `SsrfBlockIT` |
| Core flow | `ImpactServiceTest` | `GoldenFlowIT` |
| API keys and MCP | `ApiKeyServiceTest` | `ApiKeyAccessIT`, `McpToolsIT` |
| AI labels and the radar | `AssessmentPromptTest` (untrusted page text), `AssessmentParserTest`, `ClaudeChangeClassifierTest` (the request sent to Claude) | `ChangeAssessmentIT`, `RadarIT` |

<details>
<summary>Every test by name</summary>

**Unit tests** (50 in 18 classes)

- `unit/apikey/ApiKeyServiceTest`: `storesOnlyTheHashAndShowsTheKeyOnce`, `validKeyResolvesToItsProjectAndRevokedKeyDoesNot`, `lastUsedIsWrittenAtMostOnceAMinute`
- `unit/assessment/AssessmentParserTest`: `readsTheLabelAndSummary`, `rejectsAnUnknownLabelOrABrokenAnswer`, `keepsOnlyOneLineOfPlainText`, `cutsALongSummaryAtAWord`
- `unit/assessment/AssessmentPromptTest`: `fencesThePageTextInsideOneTag`, `pageTextCannotCloseTheFenceOrHideControlCharacters`, `showsAnEditWithAFewWordsOfContext`, `saysWhatItLeftOutInsteadOfCuttingSilently`
- `unit/assessment/ClaudeChangeClassifierTest`: `asksForTheFixedShapeWithNoToolsAndReadsTheAnswer`, `aRefusalIsFinal`, `aRateLimitCanBeRetried`
- `unit/auth/AuthServiceTest`: `registerStoresOnlyTheBcryptHashAndAssignsTheChosenRole`, `registerRejectsTheAdminAccountType`, `registerRejectsAnEmailThatDiffersOnlyInCase`
- `unit/content/ExtractionRuleSetPoolTest`: `equalSignaturesShareOneInstance`, `differentSignaturesGetDifferentInstances`
- `unit/content/HtmlPageAdapterTest`: `producesTheSameStableKeysOnEveryRun`, `navHeaderFooterAndScriptEditsLeaveEveryHashUnchanged`
- `unit/content/RssFeedAdapterTest`: `mapsItemsToSectionsKeyedByGuidThenLink`
- `unit/content/SourceAdapterFactoryTest`: `picksTheAdapterFromTheContentType`, `rejectsContentThatIsNeitherHtmlNorAFeed`
- `unit/dependency/DependencyServiceTest`: `createNeedsAWatch`, `sectionMustExistInTheLatestVersion`, `sameDependencyCannotBeAddedTwice`, `metadataLargerThanFourKilobytesIsRejected`, `createTrimsTextAndIsActiveByDefault`, `dependencyCannotMoveToAnotherWatch`
- `unit/exception/GlobalExceptionHandlerTest`: `aConstraintViolationIsAConflictWithTheEnvelope`
- `unit/fetch/GlobalFetchLimitsTest`: `initializeReturnsTheSameInstanceForTheSameLimits`, `initializeRefusesDifferentLimitsOnceBuilt`
- `unit/fetch/SafeFetchProxyTest`: `blocksLoopbackPrivateAndMetadataTargetsWithoutCallingTheDelegate`, `blocksARedirectToTheMetadataAddressAfterTheFirstHop`, `robotsDisallowStopsTheFetchBeforeTheDelegate`
- `unit/impact/ImpactServiceTest`: `flagsOnlyDependenciesOnTheChangedSectionAcrossProjects`, `wholePageUsesAnyChangeAndSectionDependenciesUseTheirOwnEvidence`
- `unit/notification/NotificationDispatcherTest`: `bothNotificationKindsReachBothChannels`, `sectionsWatchIsNotifiedOnlyWhenOneOfItsSectionsChanged`
- `unit/project/ProjectServiceTest`: `firstProjectGetsThePlainSlugAndTheNextOneASuffix`, `archiveSetsArchivedAtAndPausesWatchesOnce`
- `unit/security/AccessPolicyTest`: `nonMemberGetsNotFound`, `memberWithoutTheRoleGetsForbidden`, `memberWithTheRolePasses`
- `unit/watch/WatchServiceTest`: `pausingAnActiveWatchRefreshesTheSchedule`, `onlyActiveAndPausedCanBeRequested`, `watchOfAnArchivedProjectCannotBeResumed`, `archivingAProjectPausesItsActiveWatches`, `deletingAWatchRefreshesItsSourceSchedule`

**Integration tests** (31 in 18 classes)

- `integration/SourceRippleApplicationIT`: `contextLoadsAndReportsHealthy`
- `integration/admin/AdminAccessIT`: `maintainerIsForbiddenAndAdminCanListUsers`
- `integration/apikey/ApiKeyAccessIT`: `keyReadsOnlyItsOwnProject`, `keyNeverReachesPeopleOrganizationsOrWrites`, `revokedOrUnknownKeyIsUnauthorized`
- `integration/assessment/ChangeAssessmentIT`: `labelsANewChangeOnceAndShowsItInTheApiAndMcpShape`, `retriesAFailureAndStopsAfterAFinalOne`
- `integration/auth/AuthFlowIT`: `registerLoginMeLogoutThenMeIsUnauthorized`, `storesTheSessionInPostgresAndOnlyABcryptHash`
- `integration/dependency/DependencyCrudIT`: `createsReadsUpdatesAndDeletesProjectDependencies`
- `integration/exception/ErrorEnvelopeIT`: `badRequestHasTheEnvelopeAndMatchingRequestId`
- `integration/mcp/McpToolsIT`: `listToolsNamesTheThreeReadTools`, `getChangeMatchesRestAndLabelsPageText`, `mcpWithoutAKeyIsUnauthorized`
- `integration/monitor/GoldenFlowIT`: `seededWorkspaceDetectsOnlyThePaymentsChangeAndFlagsTwoProjects`
- `integration/organization/MemberAccessIT`: `addedMemberAndOwnerAreListedWithTheirRoles`, `unknownAndRepeatedEmailsAreRejected`, `onlyTheOwnerManagesMembers`, `ownerStaysAndRemovedMembersLoseAccess`
- `integration/project/ProjectCrudIT`: `fullCycleWithTheRightCodes`, `reviewerMemberReadsButCannotWriteAndOutsidersSeeNotFound`
- `integration/radar/RadarIT`: `seedsOnceAndShowsWhatItFoundToAnyoneWithoutText`
- `integration/security/CsrfProtectionIT`: `writeWithoutTheXsrfHeaderIsForbidden`
- `integration/security/RoleAccessIT`: `reviewerMemberCannotCreateAWatchButAMaintainerCan`
- `integration/security/SsrfBlockIT`: `rejectsWatchOnLocalVendorWithoutSendingARequest`
- `integration/security/TenantIsolationIT`: `anotherOrganizationsProjectLooksMissing`
- `integration/watch/WatchCrudIT`: `listsReadsUpdatesAndDeletesAWatch`, `historyEndpointsAreEmptyBeforeTheFirstCheck`, `invalidInputAndUnknownStatusAreRejected`, `reviewerCanReadButNotDeleteAndOutsidersSeeNotFound`
- `repository/auth/UserRepositoryIT`: `storesUserWithRolesAndFindsItByEmailInAnyCase`

</details>

**Security headers.** Every page and API response carries:
- a Content-Security-Policy that allows only this origin and `https://api.github.com` (for the star count);
- `Referrer-Policy: strict-origin-when-cross-origin`;
- `X-Content-Type-Options: nosniff`;
- `X-Frame-Options: DENY`.

`SecurityConfig` sets them.

**Failing-then-fixed evidence.** [#115](https://github.com/khalid999devs/SourceRipple/pull/115) changed the golden-flow test to expect a third impact, for Fitness App's `workout-planner`. The [red run](https://github.com/khalid999devs/SourceRipple/actions/runs/47111349730) fails on `GoldenFlowIT`, because a payments change must not flag Fitness App. The next commit restores the expectation and its [green run](https://github.com/khalid999devs/SourceRipple/actions/runs/47112021496) passes.

### Load test

[`loadtest/`](loadtest/) runs the image the Dockerfile builds under k6, with 512 MB of memory and the CPU capped at 0.1 (what Render’s free tier lists) or at 1 (what Cloud Run gives this service). It adds 200 watches, the most one instance allows, on vendor-style pages served by nginx. Then it asks for checks at 1, 2 and 3 a second for two minutes each. Last, 20 users at once read the dashboard API. Every page changes each minute, so nearly every check runs the whole pipeline through to a saved change. Measured on 13 December 2026.

| | 0.1 CPU, 512 MB | 1 CPU, 512 MB |
|---|---|---|
| Checks finished a minute, at 3 asked for a second | 160 | 179 |
| Checks that failed | 0 | 0 |
| p95 of a whole check, the app’s own timer | 7.0 s | 15 ms |
| p95 of a Check now request, at 3 a second | 21.9 s | 24 ms |
| Dashboard reads, 20 users at once | 0.9 a second, p95 6.5 s | 136 a second, p95 94 ms |
| Container memory, idle then peak | 374 MB, then 458 MB | 369 MB, then 475 MB |
| Java heap in use at the end | 66 MB of 323 MB | 60 MB of 323 MB |
| Start-up to ready | 596 s | 20 s |

A full instance checks 200 sources every 6 hours at most, which is 0.6 checks a minute. Under the hard 0.1 CPU cap the app still finished 160 checks a minute without one failure, about 280 times that need, though each request waited in line. At 1 CPU it kept up with everything the test can ask for.

Memory is the tighter limit. The Java heap stays under 70 MB, but class metadata, compiled code and threads hold the container near 370 MB when idle. It peaked at 475 MB of 512 MB.

Docker enforces the 0.1 CPU cap strictly, which is why start-up took 10 minutes here. The live Render app starts in under a minute, so Render lets short bursts through and its numbers sit between the two columns.

Run it with `./loadtest/run.sh`, or `APP_CPUS=1 ./loadtest/run.sh`. [`loadtest/README.md`](loadtest/README.md) explains each stage and what the test leaves out. [`loadtest/results/`](loadtest/results/) has the full tables.

## CI/CD

```mermaid
flowchart LR
  PR[Pull request / push to develop or main] --> BE[backend: ./mvnw verify]
  PR --> FE[frontend: lint, typecheck, build]
  BE --> DK[docker: build image, compose up, health check]
  FE --> DK
  DK -->|push to main| R[deploy-render]
  DK -->|push to main| C[deploy-cloudrun]
```

- Branches: `main` (production), `develop` (integration), short-lived work branches.
- `main` is protected: pull request with one approval from another member, required checks
  `backend`, `frontend`, `docker`, conversation resolution, no force pushes, admins included.
  Work reaches `develop` through pull requests that run the same checks. Full rules:
  [CONTRIBUTING.md](CONTRIBUTING.md).
- Deploys run only on a push to `main`. After the checks pass, the Render and Cloud Run jobs start
  together, and each polls `/actuator/info` until `git.commit` equals the released SHA.

## Deployment

SourceRipple deploys the same Docker image to two free hosts ([full guide](docs/deployment.md)). Only pushes to `main` deploy. After the tests and the Docker build pass, the `deploy-render` and `deploy-cloudrun` jobs in [`ci.yml`](.github/workflows/ci.yml) run in parallel, each against its own database.

**Current status.** Render is live at https://sourceripple.onrender.com. The service follows `main` with Auto-Deploy off, and the GitHub secrets `RENDER_DEPLOY_HOOK_URL` and `TICK_TOKEN` and the variable `RENDER_APP_URL` are set, so `deploy-render` deploys each release merged into `main`. Cloud Run is live at https://sourceripple-579425175956.asia-southeast1.run.app (GCP project `sourceripple-khalid`, region `asia-southeast1`) with a Neon Postgres database in Singapore. Its secrets live in Secret Manager, an hourly Cloud Scheduler job calls the tick endpoint, and `deploy-cloudrun` deploys each release through Workload Identity Federation.

Each job stays skipped until its repository variables exist. After a deploy, the job polls `/actuator/info` until `git.commit` equals the pushed SHA and fails if it never does.

| | Render + Render Postgres | Google Cloud Run + Neon |
|---|---|---|
| Role | Primary (required) | Second deployment (bonus) |
| CPU model | A sleeping instance; CPU runs while it is awake | CPU only while a request is in flight |
| Scheduler mode | `both`: an internal loop while awake, plus a GitHub cron tick every 3 h ([`scheduler-tick.yml`](.github/workflows/scheduler-tick.yml)) | `external`: only Cloud Scheduler's hourly tick; no background work |
| Database | Render Postgres Free, internal host (expires 30 days after creation) | Neon Free, direct host (not `-pooler`), `?sslmode=require` |
| How CI deploys | POST the deploy hook with `&ref=<sha>` (Auto-Deploy off) | WIF auth, push the image to Artifact Registry, `gcloud run deploy` |
| Commit shown in `/actuator/info` | `RENDER_GIT_COMMIT` (set by Render) | `GIT_COMMIT` (set by the job) |

### Render (step by step)

1. Render → New → **PostgreSQL**: Free, PostgreSQL 17, Singapore. Note the creation date.
2. Convert its **internal** connection to JDBC form:
   - `SPRING_DATASOURCE_URL=jdbc:postgresql://<internal-host>:5432/<db>`
   - user and password go in `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`, never in the URL.
3. Render → New → **Web Service** from this repository:
   - branch `main`, runtime Docker, `./Dockerfile`, Free, Singapore;
   - health check `/actuator/health`;
   - **Auto-Deploy Off**.
4. Set the environment from the table below with `SPRING_PROFILES_ACTIVE=prod` and `SOURCERIPPLE_SCHEDULER_MODE=both`. Render provides `PORT` itself.
5. Add to GitHub:
   - secret `RENDER_DEPLOY_HOOK_URL` (Settings → Deploy Hook);
   - variable `RENDER_APP_URL` (`https://<service>.onrender.com`);
   - secret `TICK_TOKEN`, equal to the service's `SOURCERIPPLE_TICK_TOKEN`.
6. Run **scheduler-tick** once from the Actions tab, then merge a release into `main`.

### Cloud Run (step by step)

Every command, with the values used for the live service, is in [docs/deployment.md](docs/deployment.md#google-cloud-run).

1. **Neon:** create a project (Postgres 17). Turn off connection pooling to get the direct host, and use `jdbc:postgresql://<host>/<db>?sslmode=require`.
2. **GCP APIs:** enable Run, Artifact Registry, IAM Credentials and Cloud Scheduler.
3. **Artifact Registry:** create the Docker repository `sourceripple` and apply [`infra/cloudrun/cleanup-policy.json`](infra/cloudrun/cleanup-policy.json), which keeps the two newest images and so stays under the free 0.5 GB.
4. **Deployer account:** create a service account with `run.admin`, `artifactregistry.writer` and `iam.serviceAccountUser`. Bind it to a Workload Identity Federation provider limited to this repository; no JSON keys.
5. **First deploy, by hand:** deploy the service once with the full environment from the table below, `SOURCERIPPLE_SCHEDULER_MODE=external` and the Cloud Run URL as `SOURCERIPPLE_PUBLIC_BASE_URL`.
   - Later CI deploys only swap the image and `GIT_COMMIT`, so no app secrets pass through Actions.
6. **GitHub settings:**
   - secrets `GCP_WIF_PROVIDER` and `GCP_SERVICE_ACCOUNT`;
   - variables `GCP_PROJECT_ID`, `GCP_REGION`, `CLOUD_RUN_SERVICE` and `CLOUD_RUN_URL`.
7. **Cloud Scheduler:** `POST <CLOUD_RUN_URL>/internal/scheduler/tick` with header `X-SR-Tick-Token`, schedule `0 * * * *`.

**Service limits.** CI keeps these on every deploy: min 0 and max 1 instance (one scheduler, free tier), 1 vCPU, 1 GiB, startup CPU boost, concurrency 20, timeout 300 s, public access. More notes: [infra/cloudrun/README.md](infra/cloudrun/README.md).

### After every release

```sh
for U in "$RENDER_APP_URL" "$CLOUD_RUN_URL"; do
  curl -fsS "$U/actuator/health"                                       # {"status":"UP"}
  curl -fsS "$U/actuator/info" | jq -r .git.commit                      # the release SHA
  curl -s -o /dev/null -w '%{http_code}\n' "$U/actuator/prometheus"     # 401
done
```

**Environment variables** (full list with comments in [`.env.example`](.env.example)):

| Variable | Purpose |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` or `prod` |
| `SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD` | JDBC connection (`jdbc:postgresql://<host>:5432/<db>`; add `?sslmode=require` for Neon) |
| `PORT` | HTTP port (injected by Render and Cloud Run) |
| `SOURCERIPPLE_PUBLIC_BASE_URL` | Absolute base URL for links |
| `SOURCERIPPLE_ENCRYPTION_KEY` | AES-GCM key for webhook secrets (32 bytes, base64) |
| `SOURCERIPPLE_ADMIN_EMAIL` / `_PASSWORD` | Bootstrap admin |
| `SOURCERIPPLE_METRICS_USERNAME` / `_PASSWORD` | Basic auth for `/actuator/prometheus` |
| `SOURCERIPPLE_TICK_TOKEN` | Token for the scheduler tick endpoint |
| `SOURCERIPPLE_SCHEDULER_MODE` | `internal`, `external` or `both` |
| `SOURCERIPPLE_MIN_INTERVAL_HOURS` | Minimum watch interval |
| `SOURCERIPPLE_FETCH_ALLOW_PRIVATE_TARGETS` | SSRF exemption, local only |
| `SOURCERIPPLE_DEMO_ENABLED` / `_DEMO_WEBHOOK_SECRET` / `_DEMO_USER_PASSWORD` | Demo kit |
| `SOURCERIPPLE_AI_ENABLED` / `ANTHROPIC_API_KEY` / `SOURCERIPPLE_AI_MODEL` | AI change labels, off by default |
| `SOURCERIPPLE_RADAR_ENABLED` | Public radar, off by default |
| `GIT_COMMIT` | Commit shown in `/actuator/info` (falls back to `RENDER_GIT_COMMIT`) |
| `JAVA_TOOL_OPTIONS` | JVM memory flags |
| `POSTGRES_DB` / `_USER` / `_PASSWORD` | Compose database |
| `GRAFANA_ADMIN_USER` / `_PASSWORD` | Compose Grafana |

## Observability

Spring Boot Actuator exposes `/actuator/health`, `/actuator/info` and `/actuator/prometheus`
(HTTP Basic with the metrics credential). Compose runs Prometheus (scrapes every 15 s) and Grafana
with a provisioned **SourceRipple Overview** dashboard: checks by outcome, fetch latency, changes,
impacts, reviews, webhook deliveries, due and failing sources, HTTP traffic, JVM and connection
pool panels.

## Contributing

SourceRipple started as a university project, but it is a working tool and we would love to see it
grow. Bug reports, small fixes and new ideas are all welcome.

- Read [CONTRIBUTING.md](CONTRIBUTING.md) for branch names, commit style and review rules.
- For anything bigger than a small fix, open an issue first so we can agree on the approach.
- Ideas we would be glad to get help with: more source types such as JSON APIs and PDFs, Slack and
  email channels, smarter section matching, and translations of the web app.
- Before opening a pull request, run `cd backend && ./mvnw verify` and
  `cd frontend && pnpm lint && pnpm typecheck`.

If SourceRipple saved you from a surprise breaking change, a star on the repository helps others find it.

## Team, license and notices

| Member | Responsibilities |
|---|---|
| Khalid (Lead) | Repository, CI/CD, infrastructure, integrations, observability, deployments |
| Ajoy | Core backend: identity, workspace, fetching, monitoring, diff, impacts |
| Imrul | Frontend foundation, product screens, notifications, webhooks UI, marketing site |

- Contributing: [CONTRIBUTING.md](CONTRIBUTING.md)
- Security: [SECURITY.md](SECURITY.md)
- License: [Apache-2.0](LICENSE)
- Third-party notices: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
