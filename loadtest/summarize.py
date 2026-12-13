"""Turns the files run.sh collects into results/RESULTS.md."""

import json
import os
import re
import subprocess
import sys
from datetime import date

STAGES = [("checks_1_per_s", 1), ("checks_2_per_s", 2), ("checks_3_per_s", 3)]
LINE = re.compile(r'^([a-zA-Z_:][a-zA-Z0-9_:]*)(\{[^}]*\})?\s+([0-9.eE+-]+|NaN)$')


def prometheus(path):
    samples = []
    with open(path) as source:
        for raw in source:
            match = LINE.match(raw.strip())
            if match:
                labels = dict(re.findall(r'(\w+)="([^"]*)"', match.group(2) or ""))
                samples.append((match.group(1), labels, float(match.group(3))))
    return samples


def buckets(samples, name, **want):
    found = {}
    for metric, labels, value in samples:
        if metric == name + "_bucket" and all(labels.get(k) == v for k, v in want.items()):
            bound = float("inf") if labels["le"] == "+Inf" else float(labels["le"])
            found[bound] = found.get(bound, 0) + value
    return found


def quantile(before, after, q):
    counts = sorted((bound, after.get(bound, 0) - before.get(bound, 0)) for bound in after)
    total = counts[-1][1] if counts else 0
    if total <= 0:
        return None, 0
    lower_bound, lower_count = 0.0, 0.0
    for bound, count in counts:
        if count >= q * total:
            if bound == float("inf"):
                return lower_bound, total
            share = (q * total - lower_count) / max(count - lower_count, 1e-9)
            return lower_bound + (bound - lower_bound) * share, total
        lower_bound, lower_count = bound, count
    return lower_bound, total


def total(samples, name, **want):
    return sum(v for m, labels, v in samples if m == name and all(labels.get(k) == x for k, x in want.items()))


def mebibytes(text):
    number, unit = re.match(r"([0-9.]+)\s*([KMG]i?B)", text.strip()).groups()
    return float(number) * {"KiB": 1 / 1024, "MiB": 1, "GiB": 1024, "KB": 1 / 1024, "MB": 1, "GB": 1024}[unit]


def ms(value):
    return "n/a" if value is None else f"{value:,.0f} ms"


def main(folder):
    with open(os.path.join(folder, "summary.json")) as source:
        k6 = json.load(source)["metrics"]

    def metric(name, stage, key):
        entry = k6.get(f"{name}{{scenario:{stage}}}")
        return entry["values"].get(key) if entry else None

    before = prometheus(os.path.join(folder, "metrics-before.txt"))
    after = prometheus(os.path.join(folder, "metrics-after.txt"))
    manual_p95, manual_count = quantile(
        buckets(before, "sourceripple_check_duration_seconds", purpose="manual"),
        buckets(after, "sourceripple_check_duration_seconds", purpose="manual"),
        0.95,
    )
    baseline_p95, baseline_count = quantile(
        {}, buckets(after, "sourceripple_check_duration_seconds", purpose="baseline"), 0.95
    )

    memory, cpu = [], []
    with open(os.path.join(folder, "stats.csv")) as source:
        for row in source:
            _, usage, percent = row.strip().split(",")
            memory.append(mebibytes(usage.split("/")[0]))
            cpu.append(float(percent.rstrip("%")))

    with open(os.path.join(folder, "startup-seconds.txt")) as source:
        startup = int(source.read().strip())

    commit = subprocess.run(["git", "rev-parse", "--short", "HEAD"], capture_output=True, text=True).stdout.strip()
    if commit and subprocess.run(["git", "status", "--porcelain"], capture_output=True, text=True).stdout.strip():
        commit += " plus uncommitted changes"
    named = re.search(r"cpus-([0-9.]+)", os.path.abspath(folder))
    cpus = os.environ.get("APP_CPUS") or (named.group(1) if named else "0.1")
    heap_max = total(after, "jvm_memory_max_bytes", area="heap") / 1024 / 1024
    heap_used = total(after, "jvm_memory_used_bytes", area="heap") / 1024 / 1024
    gc_count = total(after, "jvm_gc_pause_seconds_count") - total(before, "jvm_gc_pause_seconds_count")
    gc_seconds = total(after, "jvm_gc_pause_seconds_sum") - total(before, "jvm_gc_pause_seconds_sum")
    create = k6["watch_create_duration"]["values"]

    lines = [
        f"# Load test results ({date.today().isoformat()}, commit {commit or 'unknown'})",
        "",
        f"The app ran in Docker with 512 MB of memory and a hard cap of {cpus} CPU, from the image the Dockerfile "
        "builds. The pages it checked were served by nginx on the same Docker network, so the numbers show the app’s "
        "own work and not the internet.",
        "",
        "| Stage | Checks asked for | Checks done | Per minute | Found a change | Failed | Skipped | p95 request |",
        "| --- | --- | --- | --- | --- | --- | --- | --- |",
    ]
    stage_seconds = None
    for stage, rate in STAGES:
        requests = metric("http_reqs", stage, "count") or 0
        limited = metric("checks_rate_limited", stage, "count") or 0
        dropped = metric("dropped_iterations", stage, "count") or 0
        done = metric("checks", stage, "passes") or 0
        failed = requests - limited - done
        stage_seconds = stage_seconds or (requests + dropped) / rate
        per_minute = done / (stage_seconds / 60) if stage_seconds else 0
        lines.append(
            f"| {rate} a second | {int(requests + dropped)} | {int(done)} | {per_minute:,.0f} | "
            f"{int(metric('checks_with_change', stage, 'count') or 0)} | {int(failed)} | "
            f"{int(dropped + limited)} | {ms(metric('check_duration', stage, 'p(95)'))} |"
        )
    lines += [
        "",
        f"The app’s own timer put the p95 of a whole check at "
        f"{ms(manual_p95 * 1000 if manual_p95 is not None else None)} across all {manual_count:.0f} checks above.",
    ]

    reads = "reads_20_users"
    lines += [
        "",
        "| Dashboard reads, 20 users at once | Value |",
        "| --- | --- |",
        f"| Requests a second | {metric('http_reqs', reads, 'rate') or 0:,.1f} |",
        f"| Median | {ms(metric('http_req_duration', reads, 'med'))} |",
        f"| p95 | {ms(metric('http_req_duration', reads, 'p(95)'))} |",
        f"| Failed | {100 * (metric('http_req_failed', reads, 'rate') or 0):.1f}% |",
        "",
        "| Memory and start-up | Value |",
        "| --- | --- |",
        f"| Container memory, peak | {max(memory):,.0f} MB of 512 MB |",
        f"| Container memory, idle after start | {memory[0]:,.0f} MB |",
        f"| Java heap in use at the end | {heap_used:,.0f} MB of {heap_max:,.0f} MB |",
        f"| Garbage collection during the run | {int(gc_count)} pauses, {gc_seconds:,.1f} s in all |",
        f"| CPU, peak | {max(cpu):,.0f}% of one core |",
        f"| Start-up to ready | {startup} s |",
        f"| Adding a watch (first fetch included), median | {ms(create.get('med'))} |",
        f"| Adding a watch, p95 | {ms(create.get('p(95)'))} ({baseline_count:.0f} first checks, server p95 "
        f"{ms(baseline_p95 * 1000 if baseline_p95 is not None else None)}) |",
        "",
        "Checks asked for at 1, 2 and 3 a second each ran for the same time, walking the watches in order. "
        "A check is skipped when k6 had no free user to send it (the app was too slow to keep up) or when the "
        "app refused it because that page was checked less than a minute before.",
        "",
    ]
    print("\n".join(lines))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "results")
