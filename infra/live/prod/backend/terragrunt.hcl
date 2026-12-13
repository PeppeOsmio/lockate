include "root" {
  path = find_in_parent_folders("root.hcl")
}

terraform {
  source = "../../../modules/backend"
}

inputs = {
  project_id           = "lockate"
  region               = "europe-west4"
  image_version        = get_env("BACKEND_VERSION", "")
  supabase_ref         = "vmbmehxdvgqdvkryxfqg"
  supabase_pooler_host = "aws-1-eu-central-1.pooler.supabase.com"
  push_relay_url       = "https://push.lockate.org"
  admin_ui_origin      = "https://admin.lockate.org"
  domain               = "api.lockate.org"
}
