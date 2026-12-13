include "root" {
  path = find_in_parent_folders("root.hcl")
}

terraform {
  source = "../../../modules/push-relay"
}

inputs = {
  project_id = "lockate-staging"
  # The same region as prod's relay, which stays out of europe-west4 because released backends
  # use its run.app address
  region        = "europe-west1"
  image_version = get_env("RELAY_VERSION", "")
  domain        = "push.staging.lockate.org"
  # The key the dev Docker Compose relay reads (git-ignored)
  dev_key_file = "${get_repo_root()}/push_relay/.secrets/service-account.json"
}
