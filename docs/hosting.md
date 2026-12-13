# Hosting

[← Architecture](architecture.md)

How our own Lockate servers, staging and prod, run. Everything except the DNS is Terragrunt in
`infra/` ([Environments](architecture/environments.md) has the tree).

## Layout

| | Staging | Prod |
|---|---|---|
| Google Cloud project | `lockate-staging` | `lockate` |
| Backend | Cloud Run `lockate-backend`, `api.staging.lockate.org` | Cloud Run `lockate-backend`, `api.lockate.org` |
| Jobs | Cloud Scheduler | Cloud Scheduler |
| PostgreSQL | Supabase free project | Supabase free project |
| Push relay | Cloud Run, `push.staging.lockate.org` | Cloud Run, `push.lockate.org` |
| Admin UI | Firebase Hosting site `lockate-staging-admin`, `admin.staging.lockate.org` | Firebase Hosting site `lockate-admin`, `admin.lockate.org` |

The backend and its Scheduler jobs run in `europe-west4`, the relay in `europe-west1`
([Push relay](architecture/push-relay.md)), the Supabase projects in `eu-central-1`. The DNS of
`lockate.org` is at OVH.

## Backend

A Cloud Run service with request-based billing, scaled to zero, at most 1 instance per revision, 1 vCPU and
512 MiB, a request timeout of 60 minutes. The image is pulled from Docker Hub through an Artifact
Registry remote repository in the same region; its version is `BACKEND_VERSION` at apply time. When
an SSE stream reaches the timeout the app reconnects and gets a snapshot. Liquibase runs when an
instance starts. The service is public: `REQUIRE_API_KEY` is off on both, and the unit's
`require_api_key` turns it on.

## Database

The backend connects to Supabase through the pooler in session mode (port 5432), as
`postgres.<project ref>`, with TLS. In session mode the pooler admits as many clients as its pool
size, 15 on the free plan. Each instance has a Hikari pool of at most 5, two of them held by
`LISTEN` and `NOTIFY` ([Real-time](architecture/realtime.md)); an idle instance keeps one more and
closes the others after a minute. A deploy runs the old revision and the new one: 10 at most.

## Jobs

Two Cloud Scheduler jobs per environment POST to the backend with the `X-Jobs-Token` header
([Jobs](architecture/jobs.md)): presence every 5 minutes, retention at midnight UTC. A failed run
is tried again up to 3 times, from 30 seconds later.

## Domains

Each server name is a Cloud Run domain mapping, with a certificate managed by Google, and a CNAME
at OVH; `terragrunt output dns_records` lists the records. `lockate.org` is verified in Google
Search Console with the account that applies.

## Admin UI

A Firebase Hosting site of its own in each project, with its domain; the project's default site is
unused. `admin_ui/deploy-hosting.sh staging|prod` builds the app, writes `config.json` with that
environment's backend and deploys it. The admin API is protected by `ADMIN_API_KEY` alone
([Administration](architecture/admin.md)).

## Secrets

In Secret Manager, readable by the `backend` service account only:

| Secret | Set by |
|---|---|
| `db-password` | us: `gcloud secrets versions add db-password --data-file=-` |
| `admin-api-key` | Terraform, so it is also in the state |
| `jobs-token` | Terraform, so it is also in the state; also in the Scheduler jobs' configuration |

The Terraform state is local to each unit, git-ignored. Read a secret with
`gcloud secrets versions access latest --secret <name> --project <project>`.

## A new environment from scratch

1. Create the Supabase project; put its ref and pooler host in `infra/live/<env>/backend`.
2. Verify `lockate.org` in Google Search Console, if the applying account hasn't yet (a TXT record
   at OVH).
3. Apply `infra/live/<env>/backend` with `-target` on the APIs and secrets, add the `db-password`
   version, then apply the rest.
4. Apply `infra/live/<env>/push-relay` and `infra/live/<env>/admin-ui`, then run
   `admin_ui/deploy-hosting.sh <env>`.
5. Create the CNAMEs at OVH from each unit's `dns_records`.
