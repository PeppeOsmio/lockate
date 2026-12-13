include "root" {
  path = find_in_parent_folders("root.hcl")
}

terraform {
  source = "../../../modules/admin-ui"
}

inputs = {
  project_id = "lockate-staging"
  site_id    = "lockate-staging-admin"
  domain     = "admin.staging.lockate.org"
}
