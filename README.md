<p align="center">
  <a href="https://sourceripple.onrender.com"><img src="docs/media/cover.png" alt="SourceRipple: know which projects a web change touches. A payments page renames customer_id to customer_reference, and the change ripples out to the payment service and the checkout module." width="100%"></a>
</p>

<p align="center">
  <a href="https://github.com/khalid999devs/SourceRipple/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/khalid999devs/SourceRipple/ci.yml?branch=main&style=flat-square&label=build&labelColor=16171a&color=2f9e6e" alt="Build status"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-5055de?style=flat-square&labelColor=16171a" alt="License: Apache-2.0"></a>
  <a href="CONTRIBUTING.md"><img src="https://img.shields.io/badge/PRs-welcome-5055de?style=flat-square&labelColor=16171a" alt="Pull requests welcome"></a>
  <a href="https://github.com/khalid999devs/SourceRipple/issues?q=is%3Aissue+is%3Aopen+label%3A%22good+first+issue%22"><img src="https://img.shields.io/github/issues/khalid999devs/SourceRipple/good%20first%20issue?style=flat-square&label=good%20first%20issues&labelColor=16171a&color=5055de" alt="Open good first issues"></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-16171a?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21">
  <img src="https://img.shields.io/badge/Spring%20Boot-4.1-16171a?style=flat-square&logo=springboot&logoColor=6DB33F" alt="Spring Boot 4.1">
  <img src="https://img.shields.io/badge/React-19-16171a?style=flat-square&logo=react&logoColor=61DAFB" alt="React 19">
  <img src="https://img.shields.io/badge/TypeScript-5.9-16171a?style=flat-square&logo=typescript&logoColor=3178C6" alt="TypeScript 5.9">
  <img src="https://img.shields.io/badge/PostgreSQL-17-16171a?style=flat-square&logo=postgresql&logoColor=699ECA" alt="PostgreSQL 17">
  <img src="https://img.shields.io/badge/Docker-ready-16171a?style=flat-square&logo=docker&logoColor=2496ED" alt="Docker ready">
  <img src="https://img.shields.io/badge/MCP-server-16171a?style=flat-square&logo=modelcontextprotocol&logoColor=white" alt="MCP server">
</p>

<p align="center">
  <a href="https://sourceripple.onrender.com"><b>Live app</b></a> ·
  <a href="#quick-start"><b>Quick start</b></a> ·
  <a href="docs/README.md"><b>Docs</b></a> ·
  <a href="https://sourceripple.onrender.com/swagger-ui.html"><b>API</b></a> ·
  <a href="#contributing"><b>Contribute</b></a>
</p>

Your software depends on pages you don't control: a payment provider's API reference, a partner's
terms, a platform's release notes. When one of them changes quietly, you find out from failing
requests, and then someone has to work out which services used the part that changed.

SourceRipple watches those pages and answers that question for you. It finds the exact section that
changed, matches it to the services that rely on it, and puts the impact in front of the right team.
It is open source, and you can host it yourself.

## See it work

<p align="center">
  <img src="docs/media/sourceripple-demo.gif" alt="A vendor renames a payment field. SourceRipple detects it, flags two dependent services and sends a signed webhook." width="100%">
</p>

A payments vendor renames `customer_id` to `customer_reference`. SourceRipple finds the change, shows
the section before and after, flags the two services that use the field and sends a signed webhook.
A third service that uses a different page hears nothing.

## Why SourceRipple

A page monitor tells you that a page changed. You still have to read it, decide whether it matters
and find out who is affected. SourceRipple does those steps too.

| | Page monitor | SourceRipple |
|---|---|---|
| What you learn | The page changed | Which section changed, word by word |
| Who it affects | You work it out | Every service that depends on that section |
| Edits to menus, footers and scripts | Often an alert | Ignored |
| What happens next | An email | An inbox where the team investigates, resolves or dismisses |
| Your own systems | Varies | Signed webhooks, a REST API and an MCP server |

## Features

**Detect**
- Watch any public web page, RSS feed or Atom feed, on a schedule or with **Check now**
- Follow a whole page or only the sections you care about
- Keep a version history with a word-level diff of each section

**Connect**
- Record which service, code component or workflow relies on which section
- Get one impact for each dependency a change touches, and none for the rest
- Add optional labels that mark a change as breaking, a behaviour change or cosmetic

**Act**
- Triage impacts in a shared inbox, with the evidence, notes and history
- Receive webhooks signed with HMAC-SHA256, with retries and a delivery log
- Let a coding agent ask what changed and what to update, through a read-only [MCP server](docs/mcp.md)

**Run**
- Work in organizations and projects, with admin, maintainer and reviewer roles
- Host everything from one Docker image and a PostgreSQL database
- Watch it with Prometheus metrics and a ready-made Grafana dashboard

<table>
  <tr>
    <td width="50%"><img src="docs/media/screens/flow/4-diff-and-ripple.png" alt="A section diff with the two dependencies it affects"><br><sub>The section that changed, and the services it affects</sub></td>
    <td width="50%"><img src="docs/media/screens/flow/5-impact-triage.png" alt="The impact inbox with the review panel open"><br><sub>The inbox, where the team reviews each impact</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/screens/flow/3-change-detected.png" alt="A watched page with its check history"><br><sub>A watched page and its check history</sub></td>
    <td><img src="docs/media/screens/flow/6-webhook-delivery.png" alt="A webhook delivery with its headers and payload"><br><sub>A signed webhook delivery, with its headers and payload</sub></td>
  </tr>
</table>

## Quick start

You need Docker with Compose v2.

```sh
git clone https://github.com/khalid999devs/SourceRipple.git
cd SourceRipple
cp .env.example .env
docker compose up --build
```

Open http://localhost:8080. The stack includes a demo vendor, so you can see a change happen without
waiting for a real one:

1. Sign in as the admin with the email and password in `.env`, open **Admin → Demo** and switch the
   vendor pages to **v2**.
2. Sign in as `maintainer@demo.local` with `SOURCERIPPLE_DEMO_USER_PASSWORD` from `.env`.
3. Open the payments page under **Sources** and press **Check now**.
4. Open **Inbox** to see the two services that are affected.

Grafana is at http://localhost:3000 and Prometheus at http://localhost:9090. The values in `.env.example`
are for local use only, so replace every secret before you put an instance online. The
[deployment guide](docs/deployment.md) covers Render and Google Cloud Run.

> **Trying the live app?** It runs on free hosting and sleeps when idle, so the first visit can take a
> few minutes. The [Cloud Run mirror](https://sourceripple-579425175956.asia-southeast1.run.app)
> usually wakes faster.

## How it works

```mermaid
flowchart LR
  W[Vendor page<br/>or feed] --> F[Fetch safely]
  F --> S[Split into<br/>sections]
  S --> D[Compare with<br/>the last version]
  D --> M[Match your<br/>dependencies]
  M --> I[Impact inbox]
  M --> H[Signed webhook]
  M --> A[API and MCP]
```

SourceRipple is one Spring Boot application that also serves the React web app. PostgreSQL is the only
other thing it needs. There is no queue, cache or worker to operate. The
[architecture guide](docs/architecture.md) follows one check from start to finish.

## Engineering

We built SourceRipple to be safe to run and cheap to host. Each claim links to the code or the numbers.

- **Safe fetching.** User-supplied URLs are a classic way into a private network. Every fetch and every
  redirect is checked against private, loopback and cloud metadata addresses, and the connected address
  is checked again in case DNS changed in between. `robots.txt`, size limits and per-host pacing apply too.
  [`SafeFetchProxy`](backend/src/main/java/io/sourceripple/service/fetch/SafeFetchProxy.java)
- **No phantom webhooks.** Webhooks are saved in the same transaction as the change and sent after it
  commits. A failed delivery is retried for more than eight hours.
  [`WebhookDeliveryService`](backend/src/main/java/io/sourceripple/service/webhook/WebhookDeliveryService.java)
- **Small footprint.** With 512 MB of memory and a tenth of a CPU, one instance finished 160 checks a
  minute without a failure. With one CPU, 95% of checks finished within 15 ms, not counting internet
  latency. [Load test](loadtest/README.md)
- **Strict isolation.** Another organization's data returns 404, so it looks as if it does not exist.
  Webhook secrets are encrypted with AES-256-GCM and API keys are stored only as hashes.
  [`AccessPolicy`](backend/src/main/java/io/sourceripple/security/AccessPolicy.java)
- **Tested like production.** 81 backend tests run on every pull request, 31 of them against a real
  PostgreSQL. CI then starts the whole stack and checks it. A release passes only when the live site
  reports the commit that was tested. [`ci.yml`](.github/workflows/ci.yml)
- **Built to extend.** A new source format is one adapter, and a new destination is one channel. The
  diff and the matching do not change. [Design patterns](docs/design-patterns.md)

## Known issues and where to help

SourceRipple is young, and we would like you to know its limits before you rely on it. These are
confirmed bugs and planned improvements, each with steps and pointers into the code.

| Issue | Type | Good for |
|---|---|---|
| [#163](https://github.com/khalid999devs/SourceRipple/issues/163) Dependencies stop raising impacts after a section is renamed | Bug | Backend, some design |
| [#164](https://github.com/khalid999devs/SourceRipple/issues/164) Headings in non-Latin scripts get unstable section keys | Bug | First contribution |
| [#165](https://github.com/khalid999devs/SourceRipple/issues/165) Only the first article is watched on pages without a main element | Bug | First contribution |
| [#166](https://github.com/khalid999devs/SourceRipple/issues/166) Feeds report old entries as removed when they age out | Bug | Backend |
| [#167](https://github.com/khalid999devs/SourceRipple/issues/167) Link webhook payloads to the change page, not only to JSON | Improvement | First contribution |
| [#168](https://github.com/khalid999devs/SourceRipple/issues/168) Send impacts to Slack and Discord | Feature | Backend |
| [#169](https://github.com/khalid999devs/SourceRipple/issues/169) Watch OpenAPI documents, one section per endpoint | Feature | Backend, larger |
| [#170](https://github.com/khalid999devs/SourceRipple/issues/170) Set up component tests for the web app | Improvement | Frontend, first contribution |

Pages that only appear after JavaScript runs are not supported yet. SourceRipple tells you when it
meets one.

## Contributing

You are welcome here, wherever you live and whatever your level. Code is one way to help. Trying
SourceRipple on a page you depend on and telling us what it got wrong is just as useful.

- **Start small:** pick a [good first issue](https://github.com/khalid999devs/SourceRipple/issues?q=is%3Aissue+is%3Aopen+label%3A%22good+first+issue%22) and leave a comment to claim it.
- **Take on more:** see what needs [help](https://github.com/khalid999devs/SourceRipple/issues?q=is%3Aissue+is%3Aopen+label%3A%22help+wanted%22).
- **Report or suggest:** [open an issue](https://github.com/khalid999devs/SourceRipple/issues/new/choose). A link to the page and what you expected is enough.
- **Set up:** [CONTRIBUTING.md](CONTRIBUTING.md) explains the workflow, and the [development guide](docs/development.md) gets the code running.

Everyone who takes part follows the [code of conduct](CODE_OF_CONDUCT.md).

Found a security problem? Please report it privately, as described in [SECURITY.md](SECURITY.md).

If SourceRipple is useful to you, a star helps other people find it.

## Maintainers

[Khalid Ahammed](https://github.com/khalid999devs) · [Ajoy Saha](https://github.com/ajoycodes) · [Imrul Kayes](https://github.com/kayes2207054)

## License

[Apache-2.0](LICENSE). You can use, change and host SourceRipple, including commercially. Third-party
licenses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
