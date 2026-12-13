include "root" {
  path = find_in_parent_folders("root.hcl")
}

terraform {
  source = "../../../modules/push-relay"
}

inputs = {
  project_id = "lockate-staging"
  # Not europe-west4 like the backend: moving it would change its run.app address, which released
  # backends use as their default PUSH_RELAY_URL
  region        = "europe-west1"
  image_version = get_env("RELAY_VERSION", "")
  domain        = "push.staging.lockate.org"
  # The key the dev Docker Compose relay reads (git-ignored)
  dev_key_file = "${get_repo_root()}/push_relay/.secrets/service-account.json"
}
