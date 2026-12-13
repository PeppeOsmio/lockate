# Environments

[← Architecture](../architecture.md)

## App flavors

| Flavor | Application id | Name | Firebase config |
|---|---|---|---|
| `prod` | `com.peppeosmio.lockate` | Lockate | `lockate.firebase.*` / `LOCKATE_FIREBASE_*` |
| `staging` | `com.peppeosmio.lockate.staging` | Lockate Staging | `lockate.firebase.staging.*` / `LOCKATE_FIREBASE_STAGING_*` |

Different application ids make them separate apps: both install on one phone, each with its own
Room data, Keystore keys and FCM token, so a staging group never shows in prod. The Firebase
values (`projectId`, `appId`, `apiKey`, `senderId`) are public client config: they come from
`local.properties`, a Gradle property or the environment, and a flavor without them builds with no
pushes. Releases (`mobile-v*` tags) build `prod` only, with the values from the repository
variables; a staging APK is built locally (`./gradlew assembleStagingRelease`).

## Servers and relay

Each environment has its own Firebase project and relays, always paired: an FCM token belongs to
one project, so the staging app gets pushes only through a staging relay.

| | Prod | Staging |
|---|---|---|
| App | `com.peppeosmio.lockate` | `com.peppeosmio.lockate.staging` |
| Google Cloud / Firebase project | `lockate` | `lockate-staging` |
| Relays | Cloud Run, `push.lockate.org` | Cloud Run, `push.staging.lockate.org`, and the dev Docker Compose |

The backend's `PUSH_RELAY_URL` defaults to the prod relay on Cloud Run, so a server set up from
the released images pushes to the released app with nothing to configure. The compose backend in
`dev-docker-compose.yml` uses the staging relay (`push.staging.lockate.org`) instead, for the staging app flavor; a
backend run on the host sets `PUSH_RELAY_URL` to it. To work on the relay itself,
`docker compose --profile relay` also runs it in JVM dev mode (`localhost:3120`,
`FCM_PROJECT_ID=lockate-staging`, used with `PUSH_RELAY_URL=http://push-relay:8080`) with the key
of the `push-relay-dev` service account, which `terragrunt apply` in `infra/live/staging/push-relay` writes to
`push_relay/.secrets/service-account.json` (git-ignored). Keys exist only for staging; prod's relay
uses its Cloud Run identity. Several relays can serve one project: each holds the project's credentials,
and their rate limits are counted separately.

A staging backend is just another Lockate server, with its own database; the app picks
the server at first run anyway.

Separate projects let us change the relay, its deployment or Firebase settings without touching
the people using the app, and a leaked development key reaches only staging installs. FCM works on
the free Spark plan; only Cloud Run needs Blaze, so both projects are on it
([Hosting](../hosting.md)).

```
infra/
  modules/push-relay/          the relay's resources
  modules/backend/             the backend's resources (docs/hosting.md)
  modules/admin-ui/            the admin UI's Firebase Hosting site and domain
  live/root.hcl                shared: local state per unit, Docker Hub user from env
  live/prod/push-relay/        project lockate: Cloud Run, push.lockate.org
  live/prod/backend/           project lockate: Cloud Run, Scheduler, api.lockate.org
  live/prod/admin-ui/          project lockate: Hosting site lockate-admin, admin.lockate.org
  live/staging/push-relay/     project lockate-staging: same, and the dev key
  live/staging/backend/        project lockate-staging: same, api.staging.lockate.org
  live/staging/admin-ui/       project lockate-staging: same, admin.staging.lockate.org
```

`DOCKERHUB_USERNAME` with `RELAY_VERSION` or `BACKEND_VERSION` pick the image;
`terragrunt output dns_records` gives the records to create at OVH. State is local and not
committed: it holds the dev key, the admin API key and the jobs token.
