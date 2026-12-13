include "root" {
  path = find_in_parent_folders("root.hcl")
}

terraform {
  source = "../../../modules/backend"
}

inputs = {
  project_id           = "lockate-staging"
  region               = "europe-west4"
  image_version        = get_env("BACKEND_VERSION", "")
  supabase_ref         = "ukiksjsmxzisrfreednn"
  supabase_pooler_host = "aws-0-eu-central-1.pooler.supabase.com"
  push_relay_url       = "https://push.staging.lockate.org"
  admin_ui_origin      = "https://admin.staging.lockate.org"
  domain               = "api.staging.lockate.org"
}
