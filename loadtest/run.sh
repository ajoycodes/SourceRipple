#!/usr/bin/env bash
# Runs the SourceRipple load test and writes results/cpus-<APP_CPUS>/RESULTS.md. It needs Docker and takes about 20 minutes.
# APP_CPUS=1 ./run.sh gives the app a whole CPU instead of the free tier's tenth. KEEP=1 leaves the stack running.
set -euo pipefail
cd "$(dirname "$0")"

export APP_CPUS="${APP_CPUS:-0.1}"
# A new 32-byte key for each run. The stack is thrown away afterwards, so nothing needs to read it again.
export LOADTEST_ENCRYPTION_KEY="${LOADTEST_ENCRYPTION_KEY:-$(openssl rand -base64 32)}"
compose=(docker compose -f docker-compose.yml)
metrics=(curl -fsS -u loadtest:loadtest-metrics-not-secret http://127.0.0.1:18080/actuator/prometheus)

mkdir -p results
rm -f results/*.json results/*.txt results/*.csv results/*.log results/RESULTS.md

"${compose[@]}" build app
"${compose[@]}" --profile run pull --quiet db fixture k6
started=$(date +%s)
"${compose[@]}" up -d --wait app
echo "$(( $(date +%s) - started ))" > results/startup-seconds.txt

container=$("${compose[@]}" ps -q app)
(
  while true; do
    docker stats --no-stream --format '{{.MemUsage}},{{.CPUPerc}}' "$container" | sed "s/^/$(date +%s),/" >> results/stats.csv
    sleep 5
  done
) &
sampler=$!
trap 'kill "$sampler" 2>/dev/null || true; [ -s results/app.log ] || "${compose[@]}" logs --no-color app > results/app.log 2>&1 || true' EXIT

"${metrics[@]}" > results/metrics-before.txt
"${compose[@]}" --profile run run --rm k6 run --quiet /scripts/checks.js
"${metrics[@]}" > results/metrics-after.txt
kill "$sampler"

"${compose[@]}" logs --no-color app > results/app.log 2>&1 || true
python3 summarize.py results > results/RESULTS.md
cat results/RESULTS.md

if [ "${KEEP:-0}" != 1 ]; then
  "${compose[@]}" down -v
else
  echo "The stack is still running. To stop it, run LOADTEST_ENCRYPTION_KEY=unused docker compose -f loadtest/docker-compose.yml down -v"
fi

# Each CPU setting keeps its own copy, so a run at APP_CPUS=1 does not replace the free-tier one.
mkdir -p "results/cpus-${APP_CPUS}"
mv -f results/*.json results/*.txt results/*.csv results/*.log results/RESULTS.md "results/cpus-${APP_CPUS}/"
