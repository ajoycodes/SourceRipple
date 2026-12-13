# Architecture

SourceRipple is one layered Spring Boot application in one container. It serves the REST API, the
React single-page app (including the public site), the demo kit and the monitoring engine.
PostgreSQL is the only stateful part.

## System view

```mermaid
flowchart LR
  subgraph Clients
    B[Browser]
    R[Your webhook receiver]
    T[Tick: GitHub Actions or Cloud Scheduler]
  end
  subgraph App[SourceRipple container]
    SEC[Spring Security<br/>session + CSRF, tick token]
    API[REST controllers]
    SVC[Services]
    MON[Monitor engine]
    FETCH[SafeFetchProxy<br/>OkHttp + DNS guard]
    OUT[Webhook outbox]
    SPA[React app]
  end
  DB[(PostgreSQL)]
  WEB[(Public pages and feeds)]
  B --> SPA
  B --> SEC --> API --> SVC --> DB
  T --> SEC --> MON
  SVC --> MON --> FETCH --> WEB
  MON --> DB
  SVC --> OUT --> R
  PROM[Prometheus] -->|/actuator/prometheus| App
  GRAF[Grafana] --> PROM
```

## Layers

| Layer | Package | Rule |
|---|---|---|
| Controllers | `controller` | HTTP only: validate input, call one service, map to a DTO |
| DTOs | `dto/<feature>` | Java records; entities never leave the service layer |
| Services | `service/<feature>` | Business rules and transactions |
| Access checks | `security` | `AccessPolicy` decides membership and role for every request |
| Repositories | `repository` | Spring Data JPA |
| Errors | `exception` | One `GlobalExceptionHandler` returns `{ error, message, requestId, fieldErrors }` |

## What happens in one check

```mermaid
sequenceDiagram
  participant S as MonitorScheduler
  participant M as MonitorService
  participant F as SafeFetchProxy
  participant A as SourceAdapter
  participant C as ChangeDetectionService
  participant I as ImpactService
  participant N as NotificationDispatcher
  S->>M: claim due sources (row lease)
  M->>F: fetch(url)
  F->>F: SSRF, robots and size checks
  F-->>M: response
  M->>A: extract sections (HTML or RSS)
  A-->>M: normalized sections + hashes
  M->>C: compare with the last version
  C-->>M: changed sections
  M->>I: match dependencies on those sections
  I-->>M: new impacts
  M->>N: notify (in-app + webhook outbox)
```

1. **Claim.** Due sources are claimed with a short lease, so two instances never check the same
   source at once.
2. **Fetch.** `SafeFetchProxy` canonicalizes the URL, blocks private and reserved addresses
   (checked again after DNS), honours `robots.txt`, caps redirects and body size, and paces requests
   per host.
3. **Extract.** `SourceAdapterFactory` picks `HtmlPageAdapter` or `RssFeedAdapter`. Both return the
   same normalized sections, each with a stable key such as `payments/parameters`.
4. **Diff.** A new version is stored only when the content hash changes. Sections are compared one by
   one and a word-level diff is kept as evidence.
5. **Ripple.** Every dependency pinned to a changed section, or to the whole page, gets an impact
   in the review inbox.
6. **Notify.** Impacts go to the in-app inbox and to the webhook outbox. Deliveries are signed with
   HMAC-SHA256 and retried with backoff up to six times.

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

## When checks run

No work runs after a response is sent. Checks run inside a request or on the scheduler thread.

| Where | `SOURCERIPPLE_SCHEDULER_MODE` | Trigger |
|---|---|---|
| Local and Compose | `internal` | Loop every 60 seconds |
| Render | `both` | Loop while awake, plus a GitHub Actions tick every 3 hours |
| Cloud Run | `external` | Cloud Scheduler tick every hour |

## Security

- Session login with CSRF protection for the browser; BCrypt password hashes.
- Three roles: `ADMIN`, `MAINTAINER` and `REVIEWER`. Every read and write goes through `AccessPolicy`,
  which checks organization membership first and role second.
- Login and registration are rate limited per IP (and login per email too).
- Webhook signing secrets are stored encrypted with AES-GCM.
- `/actuator/prometheus` needs its own Basic credential; the tick endpoint needs its own token.

More detail on the patterns used inside the pipeline is in [design-patterns.md](design-patterns.md).
