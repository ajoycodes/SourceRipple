# Design patterns

SourceRipple uses six classic patterns, each where it removes a real problem rather than for show.
Every one has its own unit test, listed in the table.

| Pattern | Problem it solves | Main classes | Test |
|---|---|---|---|
| [Adapter](#adapter) | HTML pages and RSS feeds look nothing alike, but the diff engine wants one shape | `SourceAdapter`, `HtmlPageAdapter`, `RssFeedAdapter` | `HtmlPageAdapterTest`, `RssFeedAdapterTest` |
| [Factory](#factory) | Picking the right adapter from the response content type | `SourceAdapterFactory` | `SourceAdapterFactoryTest` |
| [Proxy](#proxy) | Every outbound fetch must be checked for SSRF, robots rules and limits | `SafeFetchProxy`, `OkHttpWebFetcher` | `SafeFetchProxyTest`, `SsrfBlockIT` |
| [Bridge](#bridge) | Notification types and delivery channels change independently | `ChangeNotification`, `NotificationChannel` | `NotificationDispatcherTest` |
| [Flyweight](#flyweight) | Many sources share the same extraction rules | `ExtractionRuleSetPool` | `ExtractionRuleSetPoolTest` |
| [Singleton](#singleton) | One shared budget for concurrent fetches across the app | `GlobalFetchLimits` | `GlobalFetchLimitsTest` |

Where they sit in a check:

```mermaid
flowchart LR
  T[Scheduler tick or Check now] --> P[SafeFetchProxy<br/><i>Proxy</i>]
  P --> L[GlobalFetchLimits<br/><i>Singleton</i>]
  P --> F[SourceAdapterFactory<br/><i>Factory</i>]
  F --> A[HtmlPageAdapter / RssFeedAdapter<br/><i>Adapter</i>]
  A --> R[ExtractionRuleSetPool<br/><i>Flyweight</i>]
  A --> D[Diff and impact matching]
  D --> N[ChangeNotification x NotificationChannel<br/><i>Bridge</i>]
  N --> W[Webhook outbox and in-app inbox]
```


## Adapter

The HTML and RSS adapters convert different document formats into the same
`NormalizedDocument` contract. Downstream versioning compares normalized sections
for both formats.

```mermaid
classDiagram
    class SourceAdapter {
        <<interface>>
        +kind() SourceKind
        +adapt(body, charset, baseUrl, rules) NormalizedDocument
    }
    SourceAdapter <|.. HtmlPageAdapter
    SourceAdapter <|.. RssFeedAdapter
    SourceAdapter ..> NormalizedDocument : returns
    NormalizedDocument --> NormalizedSection : contains
```

### Call path

`WatchPreviewService.preview` calls `SourceAdapterFactory.adapt`, which calls
`SourceAdapter.adapt` on the selected HTML or feed adapter.

### Evidence

[U15 · HtmlPageAdapterTest](../backend/src/test/java/io/sourceripple/unit/content/HtmlPageAdapterTest.java)
checks stable section keys and ignores page chrome.
[U16 · RssFeedAdapterTest](../backend/src/test/java/io/sourceripple/unit/content/RssFeedAdapterTest.java)
checks that feed items become sections keyed by their guid, then their link.

## Factory

`SourceAdapterFactory` indexes the registered adapters by source kind. It chooses
an adapter from the media type or a body prefix when the type is generic or
missing, then supplies the matching default rules.

```mermaid
classDiagram
    class SourceAdapterFactory {
        +select(mediaType, body) SourceAdapter
        +adapt(mediaType, body, charset, baseUrl) NormalizedDocument
    }
    WatchPreviewService --> SourceAdapterFactory : adapts fetched content
    SourceAdapterFactory --> SourceAdapter : selects registered instance
    SourceAdapterFactory --> ExtractionRuleSetPool : gets default rules
    SourceAdapter <|.. HtmlPageAdapter
    SourceAdapter <|.. RssFeedAdapter
```

### Call path

`WatchPreviewService.preview` passes the fetched media type and body to
`SourceAdapterFactory.adapt`. The factory calls `select`, gets default rules for the
adapter's kind and calls the selected adapter.

### Evidence

[U14 · SourceAdapterFactoryTest](../backend/src/test/java/io/sourceripple/unit/content/SourceAdapterFactoryTest.java)
checks that the content type picks the adapter and that a format that is
neither HTML nor a feed is rejected.

## Proxy

`SafeFetchProxy` exposes the same `WebFetcher` interface as its HTTP delegate.
It validates outbound requests and redirects, applies robots policy, and
bounds concurrent requests and the time budget. The transport also enforces
network address and response limits.

```mermaid
classDiagram
    class WebFetcher {
        <<interface>>
        +fetch(request) FetchResult
    }
    WebFetcher <|.. SafeFetchProxy
    WebFetcher <|.. OkHttpWebFetcher
    SafeFetchProxy --> WebFetcher : delegates allowed fetches
    SafeFetchProxy --> UrlCanonicalizer : validates URL
    SafeFetchProxy --> RobotsPolicyService : checks policy
    OkHttpWebFetcher --> OkHttpClient : executes HTTP
    FetchConfig ..> SafeFetchProxy : wires
    FetchConfig ..> OkHttpWebFetcher : creates delegate
```

### Call path

`WatchPreviewService.preview` calls the configured `WebFetcher`. The
`SafeFetchProxy.fetch` implementation checks policy and sends allowed requests
through `OkHttpWebFetcher.fetch`.

### Evidence

[U12/U13 · SafeFetchProxyTest](../backend/src/test/java/io/sourceripple/unit/fetch/SafeFetchProxyTest.java)
checks that blocked destinations, a redirect to a blocked address and a
robots.txt refusal all stop before the real fetcher is called.

## Bridge

A change notification has two parts that vary independently:
- **What it says:** an impact was detected, or a watched source changed.
- **How it travels:** an in-app inbox row, or a signed webhook outbox row.

`ChangeNotification` is the abstraction and holds a `NotificationChannel` implementor. With two message kinds and two channels there are four combinations, but only four small classes and no subclass per pair. A third channel (email, for example) would be one more `NotificationChannel`; neither message class would change.

```mermaid
classDiagram
    class ChangeNotification {
        <<abstract>>
        -channel NotificationChannel
        +send()
        +kind() NotificationKind
        +eventType() String
        +message() String
        +details() Map
    }
    class NotificationChannel {
        <<interface>>
        +deliver(notification)
    }
    ChangeNotification <|-- ImpactNotification
    ChangeNotification <|-- SourceChangeNotification
    ChangeNotification o--> NotificationChannel : bridge
    NotificationChannel <|.. InAppChannel
    NotificationChannel <|.. WebhookChannel
    InAppChannel --> NotificationRepository : one row per member
    WebhookChannel --> WebhookDeliveryRepository : one outbox row per endpoint
    NotificationDispatcher ..> ChangeNotification : builds and sends
    NotificationDispatcher --> NotificationChannel : every channel
```

### Call path

1. `CheckOutcomeService` records a CHANGED result.
2. In the same transaction it calls `NotificationDispatcher.dispatchChange`.
3. For each affected project and each channel, the dispatcher builds an `ImpactNotification` or `SourceChangeNotification` and calls `send()`. `send()` hands the notification to `channel.deliver(this)`.
4. `WebhookChannel` only writes outbox rows. `WebhookDeliveryService` signs and sends them after commit.

### Evidence

[U27 · NotificationDispatcherTest](../backend/src/test/java/io/sourceripple/unit/notification/NotificationDispatcherTest.java)
- `bothNotificationKindsReachBothChannels` sends both notification kinds through two recording channels and checks all four combinations.
- `sectionsWatchIsNotifiedOnlyWhenOneOfItsSectionsChanged` covers the section filter.

## Flyweight

`ExtractionRuleSetPool` shares compiled extraction rules keyed by an immutable
signature. Adapters receive document-specific bytes, charset and URL at each
call, so those inputs stay outside the shared rules.

```mermaid
classDiagram
    class ExtractionRuleSetPool {
        +get(signature) ExtractionRuleSet
        +defaultFor(kind) ExtractionRuleSet
    }
    class ExtractionRuleSet {
        +signature() Signature
    }
    SourceAdapterFactory --> ExtractionRuleSetPool : requests rules
    ExtractionRuleSetPool --> ExtractionRuleSet : shares equal rules
    ExtractionRuleSet --> Signature : identifies rules
    SourceAdapter ..> ExtractionRuleSet : uses shared rules
```

### Call path

`SourceAdapterFactory.adapt` calls `ExtractionRuleSetPool.defaultFor`, which uses
`get` to obtain or create the rule set. The factory passes that instance to the
adapter.

### Evidence

[U28 · ExtractionRuleSetPoolTest](../backend/src/test/java/io/sourceripple/unit/content/ExtractionRuleSetPoolTest.java)
checks object identity for equal signatures and distinct instances for distinct
signatures.

## Singleton

`GlobalFetchLimits` owns one immutable policy for the production JVM. A private
constructor and synchronized `initialize` enforce that identity. Repeated
initialization accepts equal settings and rejects conflicting ones.

Spring's default singleton scope gives one bean per application context.
`FetchLimitsConfig` exposes the same JVM-wide `GlobalFetchLimits` instance to
Spring-managed consumers so they can depend on it through injection.

```mermaid
classDiagram
    class GlobalFetchLimits {
        -GlobalFetchLimits(builder)
        +initialize(builder) GlobalFetchLimits$
        +getInstance() GlobalFetchLimits$
    }
    FetchLimitsConfig ..> GlobalFetchLimits : initializes bean
    WatchPreviewService --> GlobalFetchLimits : reads preview limits
    SafeFetchProxy --> GlobalFetchLimits : reads concurrency and redirect limits
    OkHttpWebFetcher --> GlobalFetchLimits : reads transport and size limits
```

### Call path

`FetchLimitsConfig.globalFetchLimits` builds the settings from
`SourceRippleProperties` and calls `GlobalFetchLimits.initialize`.
`FetchConfig` injects that policy into the proxy and HTTP fetcher.

### Evidence

[GlobalFetchLimitsTest](../backend/src/test/java/io/sourceripple/unit/fetch/GlobalFetchLimitsTest.java)
checks that the same limits return the same instance and that different limits are refused once it is built.
[U12/U13 · SafeFetchProxyTest](../backend/src/test/java/io/sourceripple/unit/fetch/SafeFetchProxyTest.java)
uses those limits while it blocks unsafe fetches.
