# Push relay

[← Architecture](../architecture.md)

A small service we run, once, that forwards pushes from any Lockate server to FCM with our Firebase
project's credentials. Code and API: [`push_relay/README.md`](../../push_relay/README.md).

## Why it's needed

The published app contains the configuration of one Firebase project, ours. Its FCM tokens belong
to that project, and FCM accepts sends to them only with an OAuth token of the project's service
account (the legacy server key was shut down in 2024). That key is a secret: whoever holds it can
push to every phone with the app, use up the quota or get the project suspended, and its permission
can't be limited to some tokens. So it can't be given to self-hosted servers. Matrix (Sygnal) and
Nextcloud solve the same problem the same way.

```mermaid
flowchart LR
    BE[Any Lockate backend] -- "POST /v1/push {token, data}" --> R[Push relay]
    R -- "+ OAuth token, FCM HTTP v1" --> F[FCM]
    F --> P[Phone]
    R -. "404: token unregistered" .-> BE
```

| Considered | Dropped because |
|---|---|
| An API key per backend, issued by us | Needs a sign-up and a key database, and tells us who self-hosts. |
| Giving backends our service-account key | See above. |
| A Firebase project per server, its config passed to the app at runtime | An FCM token from a secondary `FirebaseApp` isn't documented and could break with any SDK update, and every self-hoster would need Firebase. |

## Authentication: the token is the permission

The relay forwards any request carrying a token, like Sygnal. FCM tokens aren't public: only the
app and the servers the user registered with know them, and those may push anyway. A leaked token
lets someone wake that phone, not show anything (without the push key the app drops it), and the
rate limits bound the damage. No sign-up, no keys, no state.

Later, if needed: bind a token to the backends allowed to push to it (Nextcloud-style signed
requests), see [Roadmap](../roadmap.md).

## What it sees

The FCM token, the calling server's IP, when and how often it pushes, the registration id, the
payload size, how long the push may wait, and so that several registration ids go to the same phone.
The wait tells the kind of push (a request for a position, a place event), never its content. Not groups, members or
contents: `data` is sealed by the backend ([Push notifications](push.md)).

## API

`POST /v1/push {token, data, ttlSeconds?}`: 200 sent; 400 no token or data, more than 8 entries or
3072 characters, or a `ttlSeconds` outside 0 to 2 419 200 (28 days, the longest FCM keeps a push); 404 FCM says the token is unregistered; 429 over 30 a minute per token or 1200 per IP
(in memory, per instance); 502 any other FCM failure. FCM HTTP v1 with `android.priority = HIGH`
and `ttlSeconds` as `android.ttl`; without it FCM keeps the push as long as it can.

## How it's built and run

- Quarkus compiled native, not Spring Boot: no state and almost no code, and a native binary
  starts in milliseconds, so it can scale to zero. No Firebase Admin SDK (heavy, awkward in a native
  image): the access token comes from the metadata server on Google Cloud, or from a JWT signed with
  a service-account key file (`GOOGLE_APPLICATION_CREDENTIALS`).
- Docker image `lockate-push-relay`, released on its own (see below).
- Hosted on **Cloud Run** in the Firebase project: free tier, scales to zero, and it calls FCM with
  its own identity, so there is no key file to guard. The price: Google also sees which servers'
  IPs push. An EU VPS with a key file is the alternative; the domain in front makes the move
  invisible to servers.
- Deployed with Terragrunt (`infra/`): a module creating the `push-relay` service
  account (FCM admin role only, no key), an Artifact Registry repository proxying Docker Hub and
  the public Cloud Run service (0–3 instances, 256 MiB, `RELAY_BEHIND_PROXY=true`, CPU only while
  a request is handled, so billed per request: the relay calls FCM inside the request), its
  domain mapping (`push.lockate.org`, `push.staging.lockate.org`), and optionally a
  `push-relay-dev` service account whose key a locally run relay uses; run per environment from
  `infra/live/prod/push-relay` and `infra/live/staging/push-relay` ([Environments](environments.md)).
- Every backend pushes through the prod relay unless told otherwise: `https://push.lockate.org` is
  `PUSH_RELAY_URL`'s default, so the relay can move (another region, off Cloud Run) by changing
  the DNS. Backends up to 0.13.0 default to its run.app address
  (`https://lockate-push-relay-oz6s3hiamq-ew.a.run.app`), which the mapping leaves working: that
  is why the relay stays in `europe-west1`, under the same service name and project.
- A self-hoster who builds the app with their own Firebase project runs their own relay and sets
  `PUSH_RELAY_URL` to it; one who wants no pushes sets it empty.

## Releasing and deploying

The relay has its own tags, `relay-vX.Y.Z`. From 1.0.0 on its major is the version of the API it
serves: relay 1.x serves `/v1/push`, so any backend 1.x pushes through any relay 1.x; a 0.x relay
serves `/v1/push` before it is frozen ([Versioning](../versioning.md)). A relay that changes rarely
isn't tied to the backend's releases.

1. A `relay-vX.Y.Z` tag on `main` runs `.github/workflows/release-relay.yml`: one native build per
   architecture, merged into one image `lockate-push-relay:X.Y.Z`, also tagged `X.Y`, `X` and
   `latest`.
2. Deploying is a Terragrunt apply with that version, by hand: on staging first, then on prod once
   pushes arrive.

   ```bash
   cd infra/live/staging/push-relay   # or prod
   DOCKERHUB_USERNAME=<Docker Hub user> RELAY_VERSION=X.Y.Z terragrunt apply
   ```

   Cloud Run pins the exact version and starts a new revision; traffic moves only once it answers.
