# Load test results (2026-12-13, commit 263bcd9 plus uncommitted changes)

The app ran in Docker with 512 MB of memory and a hard cap of 0.1 CPU, from the image the Dockerfile builds. The pages it checked were served by nginx on the same Docker network, so the numbers show the app’s own work and not the internet.

| Stage | Checks asked for | Checks done | Per minute | Found a change | Failed | Skipped | p95 request |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 a second | 120 | 117 | 58 | 117 | 0 | 3 | 23,358 ms |
| 2 a second | 240 | 236 | 118 | 236 | 0 | 4 | 12,695 ms |
| 3 a second | 361 | 319 | 160 | 319 | 0 | 42 | 21,854 ms |

The app’s own timer put the p95 of a whole check at 7,012 ms across all 672 checks above.

| Dashboard reads, 20 users at once | Value |
| --- | --- |
| Requests a second | 0.9 |
| Median | 2,894 ms |
| p95 | 6,495 ms |
| Failed | 0.0% |

| Memory and start-up | Value |
| --- | --- |
| Container memory, peak | 463 MB of 512 MB |
| Container memory, idle after start | 374 MB |
| Java heap in use at the end | 66 MB of 323 MB |
| Garbage collection during the run | 32 pauses, 8.4 s in all |
| CPU, peak | 11% of one core |
| Start-up to ready | 596 s |
| Adding a watch (first fetch included), median | 847 ms |
| Adding a watch, p95 | 2,204 ms (200 first checks, server p95 1,044 ms) |

Checks asked for at 1, 2 and 3 a second each ran for the same time, walking the watches in order. A check is skipped when k6 had no free user to send it (the app was too slow to keep up) or when the app refused it because that page was checked less than a minute before.

