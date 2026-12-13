# Deployment

SourceRipple ships as one Docker image. The same image runs on two free hosts, each with its own
database, so one host can go down or be redeployed without touching the other.

| | Render | Google Cloud Run |
|---|---|---|
| URL | https://sourceripple.onrender.com | https://sourceripple-579425175956.asia-southeast1.run.app |
| Database | Render Postgres (internal host) | Neon Postgres 17, Singapore, direct host |
| Secrets | Render environment | Google Secret Manager |
| Background checks | `both`: internal loop while awake, plus a GitHub Actions tick every 3 hours | `external`: Cloud Scheduler calls the tick endpoint every hour |
| Deployed by | `deploy-render` job (deploy hook) | `deploy-cloudrun` job (Workload Identity Federation) |
| Commit in `/actuator/info` | `RENDER_GIT_COMMIT` | `GIT_COMMIT` |

## How a release goes out

1. A pull request from `develop` into `main` is approved and merged with a merge commit.
2. CI runs the backend tests, the frontend checks and a Docker smoke test.
3. When all three pass, `deploy-render` and `deploy-cloudrun` start at the same time.
4. Each job waits until `/actuator/info` on its host reports the new commit, and fails if it never does.

Nothing deploys from pull requests or from `develop`. Both jobs check
`github.event_name == 'push' && github.ref == 'refs/heads/main'`.

## Render

1. Create a **PostgreSQL** instance (Free, PostgreSQL 17, Singapore).
2. Turn its internal connection into JDBC form and keep the credentials out of the URL:
   - `SPRING_DATASOURCE_URL=jdbc:postgresql://<internal-host>:5432/<db>`
   - `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`
3. Create a **Web Service** from this repository: branch `main`, runtime Docker, health check
   `/actuator/health`, **Auto-Deploy off** (CI triggers deploys).
4. Add the environment from the table at the end of this page, with `SPRING_PROFILES_ACTIVE=prod`
   and `SOURCERIPPLE_SCHEDULER_MODE=both`. Render sets `PORT` itself.
5. In GitHub, add the secret `RENDER_DEPLOY_HOOK_URL`, the variable `RENDER_APP_URL` and the secret
   `TICK_TOKEN` (same value as the service's `SOURCERIPPLE_TICK_TOKEN`).

## Google Cloud Run

Everything below runs with `gcloud`. Replace `PROJECT` and `PROJECT_NUMBER` with your own values.

**1. Project and APIs**

```sh
gcloud projects create PROJECT
gcloud billing projects link PROJECT --billing-account=<billing-account-id>
gcloud services enable run.googleapis.com artifactregistry.googleapis.com iamcredentials.googleapis.com \
  cloudscheduler.googleapis.com secretmanager.googleapis.com cloudbuild.googleapis.com --project=PROJECT
```

**2. Image repository**, with a cleanup policy that keeps it under the free 0.5 GB:

```sh
gcloud artifacts repositories create sourceripple --repository-format=docker --location=asia-southeast1
gcloud artifacts repositories set-cleanup-policies sourceripple --location=asia-southeast1 \
  --policy=infra/cloudrun/cleanup-policy.json
```

**3. Database.** Create a Neon project in AWS Singapore. Turn connection pooling off to get the
direct host, then store the URL, user and password as secrets `sr-db-url`
(`jdbc:postgresql://<host>/<db>?sslmode=require`), `sr-db-username` and `sr-db-password`.

**4. App secrets.** Generate them straight into Secret Manager so they never sit in a file:

```sh
openssl rand -base64 32 | tr -d '\n' | gcloud secrets create sr-encryption-key --data-file=-
openssl rand -hex 24    | tr -d '\n' | gcloud secrets create sr-tick-token --data-file=-
openssl rand -base64 18 | tr -d '\n/+=' | gcloud secrets create sr-admin-password --data-file=-
openssl rand -hex 16    | tr -d '\n' | gcloud secrets create sr-metrics-password --data-file=-
```

**5. Service accounts.**

- `sr-runtime` runs the app. It only gets `secretmanager.secretAccessor` on the seven secrets.
- `sr-deployer` is used by GitHub Actions. It gets `run.admin`, `artifactregistry.writer`, and
  `iam.serviceAccountUser` on `sr-runtime`.

```sh
gcloud iam workload-identity-pools create github --location=global
gcloud iam workload-identity-pools providers create-oidc github --location=global \
  --workload-identity-pool=github --issuer-uri=https://token.actions.githubusercontent.com \
  --attribute-mapping=google.subject=assertion.sub,attribute.repository=assertion.repository \
  --attribute-condition="assertion.repository=='khalid999devs/SourceRipple'"
gcloud iam service-accounts add-iam-policy-binding sr-deployer@PROJECT.iam.gserviceaccount.com \
  --role=roles/iam.workloadIdentityUser \
  --member="principalSet://iam.googleapis.com/projects/PROJECT_NUMBER/locations/global/workloadIdentityPools/github/attribute.repository/khalid999devs/SourceRipple"
```

No JSON keys exist. Only workflows from this repository can act as the deployer.

**6. First deploy.** Build the image once and create the service with its full environment. Later
deploys from CI only swap the image and `GIT_COMMIT`.

```sh
gcloud builds submit . --tag=asia-southeast1-docker.pkg.dev/PROJECT/sourceripple/app:<sha>
gcloud run deploy sourceripple --region=asia-southeast1 \
  --image=asia-southeast1-docker.pkg.dev/PROJECT/sourceripple/app:<sha> \
  --service-account=sr-runtime@PROJECT.iam.gserviceaccount.com \
  --min-instances=0 --max-instances=1 --cpu=1 --memory=1Gi --cpu-boost \
  --concurrency=20 --timeout=300 --allow-unauthenticated \
  --set-env-vars=SPRING_PROFILES_ACTIVE=prod,SOURCERIPPLE_SCHEDULER_MODE=external,SOURCERIPPLE_ADMIN_EMAIL=<email>,SOURCERIPPLE_METRICS_USERNAME=metrics \
  --set-secrets=SPRING_DATASOURCE_URL=sr-db-url:latest,SPRING_DATASOURCE_USERNAME=sr-db-username:latest,SPRING_DATASOURCE_PASSWORD=sr-db-password:latest,SOURCERIPPLE_ENCRYPTION_KEY=sr-encryption-key:latest,SOURCERIPPLE_TICK_TOKEN=sr-tick-token:latest,SOURCERIPPLE_ADMIN_PASSWORD=sr-admin-password:latest,SOURCERIPPLE_METRICS_PASSWORD=sr-metrics-password:latest
gcloud run services update sourceripple --region=asia-southeast1 \
  --update-env-vars=SOURCERIPPLE_PUBLIC_BASE_URL=<service-url>
```

One instance at most keeps a single scheduler and stays inside the free tier. With no traffic the
service scales to zero, so the first request after a quiet spell takes a few seconds.

**7. Hourly tick.**

```sh
gcloud scheduler jobs create http sr-tick --location=asia-southeast1 --schedule="0 * * * *" \
  --uri="<service-url>/internal/scheduler/tick" --http-method=POST \
  --headers="X-SR-Tick-Token=$(gcloud secrets versions access latest --secret=sr-tick-token)"
```

**8. GitHub settings.** Secrets `GCP_WIF_PROVIDER`
(`projects/PROJECT_NUMBER/locations/global/workloadIdentityPools/github/providers/github`) and
`GCP_SERVICE_ACCOUNT`; variables `GCP_PROJECT_ID`, `GCP_REGION`, `CLOUD_RUN_SERVICE` and
`CLOUD_RUN_URL`.

## Checking a release

```sh
for U in https://sourceripple.onrender.com https://sourceripple-579425175956.asia-southeast1.run.app; do
  curl -fsS "$U/actuator/health"                                    # {"status":"UP"}
  curl -fsS "$U/actuator/info" | jq -r .git.commit                   # the release commit
  curl -s -o /dev/null -w '%{http_code}\n' "$U/actuator/prometheus"  # 401 without the metrics login
done
```

## Environment variables

The full list with comments is in [`.env.example`](../.env.example).

| Variable | Purpose |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` or `prod` |
| `SPRING_DATASOURCE_URL`, `_USERNAME`, `_PASSWORD` | JDBC connection; add `?sslmode=require` for Neon |
| `PORT` | HTTP port, set by Render and Cloud Run |
| `SOURCERIPPLE_PUBLIC_BASE_URL` | Absolute base URL used in links and webhook evidence |
| `SOURCERIPPLE_ENCRYPTION_KEY` | AES-GCM key for stored webhook secrets (32 bytes, base64) |
| `SOURCERIPPLE_ADMIN_EMAIL`, `_PASSWORD` | Bootstrap admin, created once on first start |
| `SOURCERIPPLE_METRICS_USERNAME`, `_PASSWORD` | Basic auth for `/actuator/prometheus` |
| `SOURCERIPPLE_TICK_TOKEN` | Token for `POST /internal/scheduler/tick` |
| `SOURCERIPPLE_SCHEDULER_MODE` | `internal`, `external` or `both` |
| `SOURCERIPPLE_MIN_INTERVAL_HOURS` | Shortest allowed watch interval |
| `SOURCERIPPLE_FETCH_ALLOW_PRIVATE_TARGETS` | Lets local runs fetch private addresses; never set in production |
| `SOURCERIPPLE_DEMO_ENABLED`, `_DEMO_WEBHOOK_SECRET`, `_DEMO_USER_PASSWORD` | Demo vendor and demo accounts |
| `SOURCERIPPLE_AI_ENABLED`, `ANTHROPIC_API_KEY`, `SOURCERIPPLE_AI_MODEL` | AI change labels (off by default; the model defaults to `claude-opus-5-5`) |
| `SOURCERIPPLE_RADAR_ENABLED` | Public radar of real vendor pages (off by default) |
| `GIT_COMMIT` | Commit shown in `/actuator/info` |
| `JAVA_TOOL_OPTIONS` | JVM memory flags |
