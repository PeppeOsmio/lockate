# Jobs

[← Architecture](../architecture.md)

The backend runs no job on its own: it has no scheduler, so an instance that is idle can be stopped
(Cloud Run scales to zero) and several instances don't each run the same job. An external scheduler
calls the jobs over HTTP instead, one call per run.

## The endpoints

| Endpoint | What it does |
|---|---|
| `POST /api/v1/jobs/retention` | Deletes the saved positions past the retention ([Retention](groups-and-auth.md#retention)) and the expired invites ([Invites](invites.md)), and answers how many of each. |
| `POST /api/v1/jobs/presence` | Announces "stopped sharing" for the members silent for 30 minutes ([Sharing](sharing.md)), and answers how many. Every 5 minutes. |

Each call needs the `X-Jobs-Token` header with the value of `JOBS_TOKEN`, compared in constant
time; a missing or wrong token is a 401 and runs nothing. The backend doesn't start without
`JOBS_TOKEN`, like `ADMIN_API_KEY`, so a deploy can't leave the retention off by forgetting it. The
API key filter leaves the exact job paths to this check, so the scheduler needs no API key.

A run that fails or never happens loses nothing: every read already leaves out what a job would
delete, so the next run catches up. Running one twice is harmless.

## Who calls them

- **Docker Compose**: the `jobs` service, an Alpine container whose `crond` calls the endpoints with
  `wget`, its answer or error in the container's log. `JOBS_RETENTION_CRON` sets when the retention
  runs (five fields, UTC, midnight by default); the presence job runs every 5 minutes.
- **Cloud Run**: Cloud Scheduler, with the token as a header.
- **Kubernetes**: a CronJob that sends the same request.

The admin overview tells when the retention last ran and whether it is late against
`RETENTION_ANONYMOUS_GROUP_LOCATION_CRON` ([Administration](admin.md)), so that cron must match the
scheduler's.
