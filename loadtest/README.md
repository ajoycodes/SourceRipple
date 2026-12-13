# Load test

A k6 load test for SourceRipple that runs the production image with the memory and CPU of the Render free tier.

## What it does

`run.sh` builds the image from the repository’s `Dockerfile` and starts a throwaway stack.

| Service | What it is |
|---|---|
| `app` | SourceRipple with 512 MB of memory and 0.1 CPU (change it with `APP_CPUS`) |
| `db` | PostgreSQL 17 kept in memory, so nothing is left behind |
| `fixture` | nginx serving vendor-style API docs at `http://docs.vendor.test/docs/<any name>` |
| `k6` | The load generator, on the same Docker network |

The app runs without the `prod` profile, because that profile refuses to fetch private addresses and the fixture lives on the private Docker network. It writes the same JSON logs as `prod`. Nothing else in that profile changes how a check runs.

The fixture page is about 15 KB of HTML in 12 sections. Its Status section shows the current minute, so a check made in a new minute always finds a change. Every check therefore runs the whole pipeline, from the fetch through the diff to saving a new version and a change.

The k6 script in [`k6/checks.js`](k6/checks.js) runs in four stages.

1. Setup signs up one maintainer and adds 200 watches, the most active sources an instance allows. Each watch fetches its page once when it is added.
2. Checks at 1, then 2, then 3 a second, two minutes each, through **Check now** (`POST /api/v1/watches/{id}/check`). The watches are checked in order, so the same page is never checked twice inside the app’s one-minute limit.
3. A short pause.
4. Twenty users at once read the dashboard API for two minutes. Each one lists a project’s changes, opens one and lists the project’s watches.

While k6 runs, `run.sh` records the container’s memory and CPU every 5 seconds. It also reads `/actuator/prometheus` before and after, for the server’s own check timer (`sourceripple_check_duration_seconds`), the Java heap and garbage collection.

## Run it

```bash
./loadtest/run.sh
```

It takes about 20 minutes and needs Docker. The table lands in `loadtest/results/cpus-0.1/RESULTS.md` (or the folder for your `APP_CPUS`), next to the app’s log, the raw k6 summary, the memory samples and both metrics scrapes.

```bash
APP_CPUS=1 ./loadtest/run.sh
```

gives the app a whole CPU instead of a tenth. `KEEP=1` leaves the stack running afterwards, at `http://localhost:18080`.

Every password and key in [`docker-compose.yml`](docker-compose.yml) is a fixed test value used nowhere else. The stack only listens on `127.0.0.1`.

## Results

Measured on 13 December 2026. The full tables are in [`results/cpus-0.1/RESULTS.md`](results/cpus-0.1/RESULTS.md) and [`results/cpus-1/RESULTS.md`](results/cpus-1/RESULTS.md).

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

## What it leaves out

- The pages come from nginx on the same machine, so there is no internet latency. Real vendor pages take longer to arrive, but waiting on the network costs the app little CPU.
- Checks are started with **Check now**, which skips the scheduler’s 10-second gap between requests to one host. The scheduler takes at most 10 due sources a tick, so it never asks for this many checks at once. The app’s limit of two fetches at a time still applies.
- The watches have no dependencies, so no impacts or webhooks are created.
- k6 and the app share one computer. Other containers on it can take CPU time too.
