#!/usr/bin/env bash
# Builds the admin UI and deploys it to Firebase Hosting: ./deploy-hosting.sh staging|prod
# Authenticates with the gcloud application default credentials. The site and its domain are
# Terraform's (infra/live/<env>/admin-ui); config.json is written here instead of by nginx.
set -euo pipefail
cd "$(dirname "$0")"

case "${1:-}" in
  staging) project=lockate-staging api=https://api.staging.lockate.org ;;
  prod) project=lockate api=https://api.lockate.org ;;
  *) echo "usage: $0 staging|prod" >&2; exit 1 ;;
esac

# The Yarn version package.json pins, without needing Corepack installed. Both tools are pinned:
# they run with the deployer's credentials
yarn() { npx --yes corepack@0.37.0 yarn "$@"; }

yarn install --immutable
yarn build
printf '{\n  "apiBaseUrl": "%s"\n}\n' "$api" > dist/config.json
npx --yes firebase-tools@14.27.0 deploy --only hosting:admin --project "$project" --non-interactive
