# Load test results (2026-12-13, commit 263bcd9 plus uncommitted changes)

The app ran in Docker with 512 MB of memory and a hard cap of 1 CPU, from the image the Dockerfile builds. The pages it checked were served by nginx on the same Docker network, so the numbers show the app’s own work and not the internet.

| Stage | Checks asked for | Checks done | Per minute | Found a change | Failed | Skipped | p95 request |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 a second | 121 | 120 | 60 | 71 | 0 | 1 | 28 ms |
| 2 a second | 241 | 241 | 120 | 241 | 0 | 0 | 27 ms |
| 3 a second | 361 | 360 | 179 | 360 | 0 | 1 | 24 ms |

The app’s own timer put the p95 of a whole check at 15 ms across all 721 checks above.

| Dashboard reads, 20 users at once | Value |
| --- | --- |
| Requests a second | 136.1 |
| Median | 8 ms |
| p95 | 94 ms |
| Failed | 0.0% |

| Memory and start-up | Value |
| --- | --- |
| Container memory, peak | 475 MB of 512 MB |
| Container memory, idle after start | 369 MB |
| Java heap in use at the end | 60 MB of 323 MB |
| Garbage collection during the run | 625 pauses, 4.2 s in all |
| CPU, peak | 108% of one core |
| Start-up to ready | 20 s |
| Adding a watch (first fetch included), median | 11 ms |
| Adding a watch, p95 | 69 ms (200 first checks, server p95 58 ms) |

Checks asked for at 1, 2 and 3 a second each ran for the same time, walking the watches in order. A check is skipped when k6 had no free user to send it (the app was too slow to keep up) or when the app refused it because that page was checked less than a minute before.

